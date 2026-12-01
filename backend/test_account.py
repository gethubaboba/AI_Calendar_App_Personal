"""Account and timed reminder checks against a migrated disposable database."""
import io
import os
import unittest
from datetime import datetime, timedelta, timezone
from unittest.mock import patch
from uuid import uuid4
from PIL import Image
from fastapi.testclient import TestClient
from db import SessionLocal
from main import app
from models import User, EmailVerification
from routers import account
from test_password_reset import MAIL_ENV


@unittest.skipUnless(os.getenv("MFA_TEST_DATABASE_URL"), "Requires explicitly selected disposable PostgreSQL")
class AccountTest(unittest.TestCase):
    def setUp(self):
        self.client=TestClient(app)
        self.addCleanup(self.client.close)
        self.login="qa_"+uuid4().hex
        self.password="Account-test-password-42!"
        result=self.client.post('/api/auth/register',json={"username":self.login,"password":self.password})
        self.assertEqual(201,result.status_code,result.text)
        self.client.headers['Authorization']='Bearer '+result.json()['access_token']
        self.uid=self.client.get('/api/auth/me').json()['id']
        self.addCleanup(self.cleanup)

    def cleanup(self):
        with SessionLocal() as db:
            db.query(User).filter_by(id=self.uid).delete();db.commit()

    def test_email_less_login_preferences_and_password_change(self):
        me=self.client.get('/api/auth/me').json()
        self.assertIsNone(me['email']);self.assertEqual(self.login,me['username'])
        self.assertEqual(200,self.client.post('/api/auth/login',json={'identifier':self.login.upper(),'password':self.password}).status_code)
        response=self.client.patch('/api/account',json={'name':'Новое имя','theme':'dark','reminder_minutes':15,'timezone':'Europe/Moscow','reminders_enabled':True})
        self.assertEqual(200,response.status_code,response.text);self.assertEqual('dark',response.json()['theme'])
        for data in ({'theme':'other'},{'timezone':'Missing/Zone'},{'reminder_minutes':-1},{'theme':None}):
            self.assertEqual(422,self.client.patch('/api/account',json=data).status_code)
        old=self.client.headers['Authorization']
        response=self.client.post('/api/account/password',json={'password':self.password,'new_password':'Changed-account-pass-42!'})
        self.assertEqual(200,response.status_code,response.text)
        self.assertEqual(401,self.client.get('/api/auth/me',headers={'Authorization':old}).status_code)
        self.assertEqual(200,self.client.post('/api/auth/login',json={'identifier':self.login,'password':'Changed-account-pass-42!'}).status_code)

    def test_unique_login_and_renaming_requires_password(self):
        self.assertEqual(409,self.client.post('/api/auth/register',json={'username':self.login.upper(),'password':self.password}).status_code)
        self.assertEqual(422,self.client.patch('/api/account',json={'username':'changed_'+uuid4().hex}).status_code)
        response=self.client.patch('/api/account',json={'username':'renamed_'+uuid4().hex,'password':self.password})
        self.assertEqual(200,response.status_code,response.text)

    def test_note_time_and_reminder_advance(self):
        self.assertEqual(422,self.client.post('/api/notes',json={'text':'Task','time':'13:00'}).status_code)
        day=(datetime.now(timezone.utc)+timedelta(days=2)).date().isoformat()
        note=self.client.post('/api/notes',json={'text':'Нужно убраться','note_date':day,'time':'13:00'}).json()
        self.assertEqual('13:00:00',note['time'])
        self.client.patch('/api/account',json={'timezone':'Europe/Moscow','reminder_minutes':15,'reminders_enabled':True})
        schedule=self.client.get('/api/account/reminders').json()
        reminder=next(r for r in schedule if r['key']=='note:'+str(note['id']))
        expected=datetime.fromisoformat(day+'T09:45:00+00:00').timestamp()*1000
        self.assertEqual(int(expected),reminder['trigger_at'])
        response=self.client.put('/api/notes/'+str(note['id']),json={'note_date':None})
        self.assertIsNone(response.json()['time']);self.assertEqual([],self.client.get('/api/account/reminders').json())

    def test_email_proof_is_required_and_single_use(self):
        email='mail-'+uuid4().hex+'@example.com'
        with patch.dict(os.environ,MAIL_ENV),patch('routers.account.reset_mail.send_reset_mail',return_value=True) as mail:
            response=self.client.post('/api/account/email/request',json={'email':email,'password':self.password})
            self.assertEqual(200,response.status_code,response.text)
            code=mail.call_args.args[2]
        self.assertEqual(8,len(code))
        self.assertEqual(401,self.client.post('/api/auth/login',json={'identifier':email,'password':self.password}).status_code)
        self.assertEqual(400,self.client.post('/api/account/email/confirm',json={'code':'00000000' if code!='00000000' else '11111111'}).status_code)
        result=self.client.post('/api/account/email/confirm',json={'code':code})
        self.assertEqual(200,result.status_code,result.text)
        self.client.headers['Authorization']='Bearer '+result.json()['access_token']
        self.assertTrue(self.client.get('/api/auth/me').json()['email_verified'])
        self.assertEqual(200,self.client.post('/api/auth/login',json={'identifier':email.upper(),'password':self.password}).status_code)
        self.assertEqual(400,self.client.post('/api/account/email/confirm',json={'code':code}).status_code)

    def test_avatar_is_validated_and_normalized(self):
        self.assertEqual(422,self.client.put('/api/account/avatar',content=b'<svg/>').status_code)
        raw=io.BytesIO();Image.new('RGB',(800,600),'green').save(raw,format='PNG')
        response=self.client.put('/api/account/avatar',content=raw.getvalue())
        self.assertEqual(200,response.status_code,response.text)
        self.assertTrue(response.json()['avatar_url'].startswith('data:image/jpeg;base64,'))
        self.assertIsNone(self.client.delete('/api/account/avatar').json()['avatar_url'])

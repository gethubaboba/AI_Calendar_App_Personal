class AuthPage {
  constructor(page){this.page=page;this.username=page.locator('#auth-email');this.password=page.locator('#auth-password');this.alert=page.locator('form').getByRole('alert');}
  async open(){await this.page.goto('./auth/');return this;}
  async login(user,password){await this.username.fill(user);await this.password.fill(password);await this.page.locator('button[type=submit]').click();return new CalendarPage(this.page);}
  async register(user,password){await this.page.getByRole('button',{name:'Регистрация',exact:true}).click();await this.username.fill(user);await this.password.fill(password);await this.page.getByRole('button',{name:'Создать аккаунт',exact:true}).click();return new CalendarPage(this.page);}
}
class EventDialog {
  constructor(page){this.page=page;this.root=page.getByRole('dialog');this.title=this.root.getByPlaceholder('Например: Встреча с командой');this.start=this.root.locator('input[type=time]').nth(0);this.end=this.root.locator('input[type=time]').nth(1);this.category=this.root.getByRole('combobox',{name:'Категория'});this.alert=this.root.getByRole('alert');}
  async fill(title,start='',end=''){await this.title.fill(title);await this.start.fill(start);await this.end.fill(end);return this;}
  async save(){await this.root.getByRole('button',{name:/^(Создать|Сохранить)$/}).click();return new CalendarPage(this.page);}
  async cancel(){await this.root.getByRole('button',{name:'Отмена',exact:true}).click();return new CalendarPage(this.page);}
  async selectCategory(name){await this.category.fill(name);await this.root.getByRole('option',{name,exact:true}).getByRole('button').click();return this;}
}
class CalendarPage {
  constructor(page){this.page=page;this.heading=page.getByRole('button',{name:'Предыдущий период',exact:true});}
  async open(){await this.page.goto('./dashboard/');return this;}
  async create(){await this.page.getByRole('button',{name:'+ Создать событие',exact:true}).click();return new EventDialog(this.page);}
  async edit(){await this.page.getByRole('button',{name:'Редактировать событие'}).first().click();return new EventDialog(this.page);}
  async remove(){this.page.once('dialog',d=>d.accept());await this.page.getByRole('button',{name:'Удалить событие'}).first().click();return this;}
}
class NotesPage {
  constructor(page){this.page=page;this.dialog=page.getByRole('dialog');this.title=this.dialog.getByPlaceholder('Название заметки');this.description=this.dialog.getByPlaceholder('Дополнительные детали...');}
  async open(){await this.page.goto('./notes/');return this;}
  async create(){await this.page.getByRole('button',{name:'+ Новая заметка',exact:true}).click();return this;}
  async fill(title,text=''){await this.title.fill(title);await this.description.fill(text);return this;}
  async save(){await this.dialog.getByRole('button',{name:/^(Создать|Сохранить)$/}).click();return this;}
  async edit(){await this.page.getByRole('button',{name:'Редактировать заметку'}).first().click();return this;}
  async remove(){this.page.once('dialog',d=>d.accept());await this.page.getByRole('button',{name:'Удалить заметку'}).first().click();return this;}
}
module.exports={AuthPage,CalendarPage,EventDialog,NotesPage};

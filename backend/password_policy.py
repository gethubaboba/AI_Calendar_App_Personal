"""One password policy for registration and recovery; existing logins stay valid."""

COMMON_PASSWORDS = {
    "password1234", "password12345", "password123456", "password123!",
    "qwerty123456", "qwerty12345678", "123456789012", "123456789012345",
    "letmein123456", "admin12345678", "changeme12345",
}
MESSAGE = ("Используйте пароль от 12 символов, до 72 байт UTF-8. "
           "Простой или распространённый пароль не подходит.")


def validate_password(password: str) -> str:
    try:
        byte_length = len(password.encode("utf-8"))
    except UnicodeError:
        raise ValueError("Пароль должен содержать допустимые символы UTF-8.") from None
    if (not 12 <= len(password) <= 72 or byte_length > 72
            or len(password.strip()) < 12 or "\x00" in password
            or password.isdigit() or len(set(password)) < 4
            or password.casefold() in COMMON_PASSWORDS):
        raise ValueError(MESSAGE)
    return password

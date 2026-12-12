from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    provider: str = "mock"
    model: str = "mock-model"
    api_base_url: str = ""
    api_key: str = ""
    database_path: str = "./dexter.sqlite3"
    access_token: str = ""
    max_output_tokens: int = 8192

    model_config = SettingsConfigDict(env_prefix="DEXTER_", env_file=".env", extra="ignore")


settings = Settings()

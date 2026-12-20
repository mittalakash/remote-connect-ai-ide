from __future__ import annotations

from fastapi import HTTPException, status
from google.auth.transport import requests as google_requests
from google.oauth2 import id_token as google_id_token

from .config import settings

_REQUEST = google_requests.Request()


def verify_user_access(
    authorization_header: str | None,
    requested_email: str | None = None,
) -> str | None:
    """
    Validates the caller's Google ID token when configured.
    Returns the verified email (lowercase), or None in open dev mode when no token is passed.
    """
    token = None
    if authorization_header and authorization_header.lower().startswith("bearer "):
        token = authorization_header[7:].strip()

    if token and settings.google_client_ids:
        last_err: Exception | None = None
        for cid in settings.google_client_ids:
            try:
                info = google_id_token.verify_oauth2_token(token, _REQUEST, audience=cid)
                verified_email = str(info.get("email", "")).strip().lower()
                if not verified_email or not info.get("email_verified", False):
                    raise HTTPException(
                        status_code=status.HTTP_401_UNAUTHORIZED,
                        detail="Google account email is not verified",
                    )
                if requested_email and verified_email != requested_email.strip().lower():
                    raise HTTPException(
                        status_code=status.HTTP_403_FORBIDDEN,
                        detail="Token email does not match requested account",
                    )
                return verified_email
            except HTTPException:
                raise
            except Exception as exc:  # noqa: BLE001
                last_err = exc
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail=f"Invalid Google ID token: {last_err}",
        )

    if settings.allow_dev_auth:
        return requested_email.strip().lower() if requested_email else None

    raise HTTPException(
        status_code=status.HTTP_401_UNAUTHORIZED,
        detail="Missing Google ID token",
    )

from collections import OrderedDict
import hashlib
import time

import httpx
from fastapi import Header, HTTPException

from backend.config import settings

_CACHE_SECONDS = 300
_CACHE_LIMIT = 1000
_user_cache: OrderedDict[str, tuple[float, str]] = OrderedDict()


async def _fetch_user_id(token: str) -> str | None:
    """Return the Supabase user id for a valid token, or None for an invalid token."""
    url = settings.APP_SUPABASE_URL.rstrip("/") + "/auth/v1/user"
    headers = {
        "apikey": settings.APP_SUPABASE_KEY,
        "Authorization": f"Bearer {token}",
    }
    try:
        async with httpx.AsyncClient(timeout=15) as client:
            response = await client.get(url, headers=headers)
    except httpx.HTTPError as exc:
        raise HTTPException(503, "Sign-in service is unavailable") from exc
    if response.status_code != 200:
        return None
    try:
        user_id = response.json().get("id")
    except (ValueError, AttributeError):
        return None
    return user_id if isinstance(user_id, str) and user_id else None


async def app_user(authorization: str | None = Header(None)) -> str:
    """Validate a native-app Supabase bearer token and return its user id."""
    if not settings.APP_SUPABASE_URL or not settings.APP_SUPABASE_KEY:
        raise HTTPException(503, "App sign-in is not configured")
    scheme, _, token = (authorization or "").partition(" ")
    token = token.strip()
    if scheme.lower() != "bearer" or not token:
        raise HTTPException(401, "Sign in again")

    digest = hashlib.sha256(token.encode("utf-8")).hexdigest()
    now = time.monotonic()
    cached = _user_cache.get(digest)
    if cached:
        expires, user_id = cached
        if expires > now:
            _user_cache.move_to_end(digest)
            return user_id
        del _user_cache[digest]

    user_id = await _fetch_user_id(token)
    if not user_id:
        raise HTTPException(401, "Sign in again")

    now = time.monotonic()
    for old_digest, (expires, _) in list(_user_cache.items()):
        if expires <= now:
            _user_cache.pop(old_digest, None)
    _user_cache[digest] = (now + _CACHE_SECONDS, user_id)
    _user_cache.move_to_end(digest)
    while len(_user_cache) > _CACHE_LIMIT:
        _user_cache.popitem(last=False)
    return user_id

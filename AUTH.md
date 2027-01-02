# ChatGPT sign-in

Codex for Android is an independent open-source app. It uses OpenAI’s documented [Sign in with ChatGPT for open-source apps](https://developers.openai.com/siwc/token-sharing-open-source). This replaces the older CLI sign-in buttons and does not require copying credentials from the desktop client. It does not change account eligibility, plan permissions, age or workspace restrictions, regional policies, or rate limits.

## Try on your phone

1. Install the new signed ARM64 preview over your previous test build. Open **Sign in → Continue with ChatGPT**.
2. Complete sign-in and approve the independent app’s registration and eligible ChatGPT plan usage at the OpenAI authorization website in your system browser. Read the permission screen before approving.
3. Return to Codex after the local callback page says authorization was received. Wait for the account and model list to load. The composer displays **Using ChatGPT plan · Manage usage** when the plan-enabled engine is ready.
4. Open the model picker, choose an available model, and send a short test prompt in a new thread without a private project selected. A completed streamed answer is the acceptance test for live inference.
5. Quit and reopen the app to verify it reconnects. Switch accounts through **Account**, or select **Sign out** to revoke the active session. Other registrations can be reauthorized without registering again.

If no plan permission was granted, identity sign-in can succeed while inference remains disabled. Use **Account → Enable ChatGPT plan usage** to review permissions or choose a supported custom provider. Never send OAuth callback URLs, authorization codes, tokens, or password screenshots in a bug report. Report only the visible error category/status, what step failed, and phone/app versions.

## Technical design

- Browser authorization uses the public dynamic-registration client and this installation’s persisted random host ID. Every attempt generates independent random state, nonce and PKCE verifier; the callback is a temporary listener on 127.0.0.1, with a random available port and exact fixed path. The callback page confirms receipt only.
- The app exchanges a validated callback with the OpenAI token endpoint using the issued client ID. The returned ID token must have a valid RS256 signature from the published JWKS and matching issuer, audience, expiration and nonce. Reauthorization also checks the saved subject. Scope checks determine whether the app can request ChatGPT plan inference.
- Registration records and tokens are encrypted with AES-GCM using an Android Keystore key. Sign-out attempts revocation, removes local credentials, and retains the issued client mapping for reauthorization. A revocation failure is disclosed. Tokens are not stored in browser storage, project files, source control, or model prompts.
- Account models are obtained from the public API using the active OAuth token. App-server uses an explicitly configured public Responses API provider with the token in the child’s private environment, HTTP streaming, and non-stored responses. It does not use the desktop OAuth client ID or private ChatGPT endpoints.
- Refresh is serialized within the app process, near expiry on resume or before another turn. Rotation updates the encrypted record together. The app restarts the engine when the token changes; ephemeral threads start new model sessions after confirmation, while their local transcript remains available. Offline conversations, custom providers and separate account registrations have separate history groups.
- The preview never sends a prompt automatically after login or refresh. Account and regional restrictions are shown as errors; no alternate billing path is silently selected.

## Verification and limitations

`python3 tests/auth.py` generates disposable OAuth identities and tests loopback delivery, invalid state/host/path, duplicate parameters, authorization cancellation, registration mismatches, signature and claim validation, scope gating, refresh records and catalog filtering. `tests/engine.py` tests local app-server streaming and tool calls with a fake bearer credential. Android emulator smoke tests exercise the account sheet and cancellation without authorizing an account. The separate test-only instrumentation package verifies Android Keystore encryption and reopening a signed-out registration.

These tests do not verify that OpenAI will authorize a specific account or accept a live inference request. Test the five steps above on a physical phone. Account and model availability are controlled by OpenAI. If Android kills the app while the browser is open, restart sign-in to obtain a new callback.

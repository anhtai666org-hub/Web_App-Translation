# Swift Translate

A mobile-first AI translation web app built for Vercel.

## Deploy
1. Import this repository into Vercel.
2. Add environment variables:
   - `GEMINI_API_KEY`: server-side Gemini API key (optional if each user enters their own key with ✦).
   - `GEMINI_MODEL`: Gemini model name, for example `gemini-2.5-flash`.
3. Deploy.

The browser never receives the server environment key. A user-provided key is stored in that browser's localStorage and sent only to the app's same-origin API route.

## Notes
- The ✦ button opens API key settings.
- The screen translation control is currently a visual UI toggle only. A normal website cannot capture and translate other apps' screens or create an Android floating overlay without a native Android companion app and the required OS permissions.
- The settings button is intentionally a placeholder.
- The translation endpoint treats all user input as text to translate, including questions and imperative sentences.

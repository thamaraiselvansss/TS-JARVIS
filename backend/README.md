# TS JARVIS AI backend

This Cloudflare Worker keeps the OpenAI API key on the server. Never put the key in the Android app or commit it to GitHub.

## Deploy
1. Create a Cloudflare account and open Workers & Pages.
2. Create a Worker named `ts-jarvis-ai`.
3. Replace its starter code with `src/index.js` from this folder and deploy.
4. In Worker settings, add a **secret** named `OPENAI_API_KEY` with your OpenAI API key.
5. Optionally add a variable named `OPENAI_MODEL` if your API account uses a different available model. Default: `gpt-6.2-astra`.
6. Copy the Worker URL, such as `https://ts-jarvis-ai.<your-subdomain>.workers.dev`.

## Connect Android
In `app/src/main/java/com/tsjarvis/app/MainActivity.kt`, replace AI_ENDPOINT with your Worker URL plus `/chat`. Commit the change and run the **Build TS JARVIS APK** GitHub Actions workflow. Install the new APK.

## Notes
- The app sends the last few turns for conversational context.
- AI requests require an OpenAI API account with billing/usage enabled; usage may incur charges.
- This starter has basic input limits but is not production hardened. Add authentication and per-user rate limiting before sharing it widely.
- Keep the API key only in the Cloudflare Worker secret, never in Android source, APKs, or GitHub.

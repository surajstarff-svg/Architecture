# Architecture — Arohi AI rebuild workspace

This repository now contains a working copy of the available Arohi AI website and Android source from `surajstarff-svg/Arohi`, plus a first backend reconstruction scaffold.


## Current state
- Website and Android source copied from the existing Arohi repository.
- Android debug APK build workflow added.
- Worker source added at `worker/src/index.js`.
- Basic Worker tests and a GitHub Actions test workflow added.
- Wrangler configuration added for the existing Worker name, `solid-ai-api`.

## Important safety and deployment notes
- The original `Arohi` repository is left unchanged.
- The old Cloudflare Worker source was not present in the source repository. The new Worker is a reconstruction from the clients' observed request/response contract, not a recovered copy of the old source.
- The Worker is **not deployed**. The live Cloudflare Worker has not been changed.
- The Gemini key must be configured as a Cloudflare Worker secret named `GEMINI_API_KEY`; never commit it to GitHub or put it in website/Android code.
- The website and Android clients expect `POST /api/chat` with `{ message, history }` and a JSON response containing `{ ok, reply }`.
- Before connecting this source to the live Worker, verify the Cloudflare Build settings, secret binding, and rate/abuse controls. Do not deploy until tests pass and the live endpoint compatibility is confirmed.

## Remaining work
1. Complete the Worker and Android CI checks.
2. Validate the website and Android request/response behavior against a test Worker.
3. Review API usage limits and abuse protections.
4. Connect Cloudflare Builds only after the above checks and confirm the deployment target.
5. Add remaining features (search, files, image generation, live data, and agent workflows) in separate tested stages.

# Architecture — Arohi AI rebuild workspace

This repository is a working copy of the available Arohi AI website and Android source from `surajstarff-svg/Arohi`.

## Important
- The original `Arohi` repository is left unchanged.
- The Cloudflare Worker source for `solid-ai-api.surajstarff.workers.dev` was not present in the source repository and is not included here.
- No API keys, secrets, or credentials are stored in this repository.
- Existing Android and website clients currently refer to the deployed Worker endpoint. Backend reconstruction must preserve the existing request/response contract and be tested before deployment.

## Next steps
1. Audit the copied website and Android sources.
2. Recover or reconstruct a compatible Worker API implementation.
3. Add secure deployment configuration without committing secrets.
4. Run website and Android checks before any deployment.

# SURAJ RUD FF — सर्वर सेटअप

यह Worker पुराने Arohi Worker से अलग है। डेटा Cloudflare D1 में रहेगा।

## Routes
- GET /health
- POST /api/player/register — nickname और Free Fire UID से अकाउंट बनाता है; लौटाया गया bearer token निजी रखें।
- GET /api/player/me — खिलाड़ी प्रोफ़ाइल।
- GET /api/matches — खुले/लाइव मैच।
- POST /api/matches/:id/join — खिलाड़ी मैच जॉइन करे।
- GET /api/leaderboard — शीर्ष 50 स्कोर।
- POST /api/claims — केवल सहायता/क्लेम नोट रिकॉर्ड; नकद भुगतान या निकासी नहीं।
- POST /api/admin/matches — मैच बनाना।
- POST /api/admin/matches/:id/room — रूम जानकारी सेट करना।
- POST /api/admin/matches/:id/result — मैच में शामिल खिलाड़ी को पॉइंट देना।
- GET /api/admin/claims और POST /api/admin/claims/:id — क्लेम नोट देखना/बंद करना।

## Cloudflare पर चालू करने के लिए (अभी deploy नहीं हुआ)
1. Cloudflare Dashboard में D1 database `suraj-rud-ff-db` बनाएँ।
2. Database ID को `wrangler.toml` में डालें।
3. इस folder में जाकर `npx wrangler d1 migrations apply suraj-rud-ff-db --remote` चलाएँ।
4. Worker secret सेट करें: `npx wrangler secret put ADMIN_API_KEY` (कम से कम 32 अक्षरों का random secret; इसे चैट/GitHub में न भेजें)।
5. `npx wrangler deploy` चलाएँ।
6. `/health` पर databaseConfigured=true जाँचें।

किसी भी खिलाड़ी का token या Admin Secret सार्वजनिक न करें। Room password केवल अधिकृत खिलाड़ियों को दिखाने वाला ऐप endpoint अभी लागू नहीं है; इसे सभी मैचों के सार्वजनिक API में शामिल नहीं किया गया है।
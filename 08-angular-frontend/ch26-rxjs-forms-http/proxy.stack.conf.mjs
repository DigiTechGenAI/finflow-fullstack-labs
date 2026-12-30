// Chapter 26, the stack build (npm run start:stack): /api goes to the Chapter 20 API container. Its port is
// FINFLOW_API_PORT, as in the Compose file (default 8080). The page and the API then share an origin, like
// `npm start` with the mock; Keycloak stays on its own origin (http://localhost:8180).
const port = process.env.FINFLOW_API_PORT ?? '8080';
export default { '/api': { target: `http://127.0.0.1:${port}`, secure: false } };

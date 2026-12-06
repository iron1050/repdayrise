import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

// In development the API comes from `npm run dev` in ../backend; proxying it keeps the page and the API on one
// origin, as they are in production, so the session cookie works the same way.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: { "/v1": "http://127.0.0.1:8787" },
  },
});

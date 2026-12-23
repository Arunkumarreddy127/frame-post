import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig({
  plugins: [react()],
  server: {
    allowedHosts: ["test1.oneappstore.in", "framepost.oneappstore.in"],
    port: 5173,
    proxy: {
      "/api": "http://localhost:8080",
    },
  },
});

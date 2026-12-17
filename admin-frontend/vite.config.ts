import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig({
  plugins: [react()],
  server: {
    allowedHosts: [
      "test1.admin.oneappstore.in",
      "admin.framepost.oneappstore.in",
    ],
    port: 5174,
    proxy: {
      "/api": "http://localhost:8080",
    },
  },
});

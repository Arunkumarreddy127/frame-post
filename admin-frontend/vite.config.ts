import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig({
  plugins: [react()],
  server: {
    allowedHosts: [
      "admin.test1.oneappstore.in",
      "admin.framepost.oneappstore.in",
    ],
    port: 5174,
    proxy: {
      "/api": "http://localhost:8082",
    },
  },
});

import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import tailwindcss from "@tailwindcss/vite";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const revision = process.env.GG_BUILD_REVISION || "unknown";
if (revision !== "unknown" && !/^[0-9a-f]{40}$/.test(revision)) {
  throw new Error("GG_BUILD_REVISION must be a full Git revision");
}
const rawBase = process.env.VITE_BASE_PATH || "/";
const base = rawBase.endsWith("/") ? rawBase : `${rawBase}/`;

export default defineConfig({
  base,
  plugins: [
    react(),
    tailwindcss(),
    {
      name: "build-revision",
      apply: "build",
      transformIndexHtml() {
        return [{ tag: "meta", attrs: { name: "gg-revision", content: revision } }];
      },
    },
  ],
  resolve: {
    alias: {
      "@": path.resolve(__dirname, "./src"),
    },
  },
  define: {
    "import.meta.env.VITE_ADMIN_APP": JSON.stringify("true"),
  },
  server: {
    host: "0.0.0.0",
    port: 3001,
    allowedHosts: true,
    proxy: {
      "/api": "http://localhost:8080",
    },
  },
});

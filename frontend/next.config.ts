import type { NextConfig } from "next";
import packageJson from "./package.json";

const backendOrigin = process.env.BACKEND_ORIGIN;

const nextConfig: NextConfig = {
  env: {
    NEXT_PUBLIC_APP_VERSION: packageJson.version,
  },
  output: process.env.NEXT_OUTPUT_STANDALONE === "true" ? "standalone" : undefined,
  ...(backendOrigin && {
    async rewrites() {
      return [
        {
          source: "/api/:path*",
          destination: `${backendOrigin}/api/:path*`,
        },
      ];
    },
  }),
};

export default nextConfig;

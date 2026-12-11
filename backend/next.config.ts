import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  // Mongoose must stay a Node dependency, never bundled into edge chunks.
  serverExternalPackages: ["mongoose"],
  poweredByHeader: false,
};

export default nextConfig;

import mongoose from "mongoose";

/**
 * One connection per server process. In dev, Next hot-reloads modules, so the promise is
 * kept on globalThis to avoid opening a new pool on every edit.
 */
const g = globalThis as unknown as { __mongoose?: Promise<typeof mongoose> };

export function connectDb(): Promise<typeof mongoose> {
  const uri = process.env.MONGODB_URI;
  if (!uri) throw new Error("MONGODB_URI is not set");
  if (!g.__mongoose) {
    mongoose.set("strictQuery", true);
    g.__mongoose = mongoose.connect(uri, { maxPoolSize: 10, serverSelectionTimeoutMS: 8_000 }).catch((e) => {
      g.__mongoose = undefined; // allow the next request to retry
      throw e;
    });
  }
  return g.__mongoose;
}

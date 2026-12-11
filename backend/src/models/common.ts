import { Schema } from "mongoose";

/**
 * Every synced document carries the client's own fields (named exactly as in the DTO) plus:
 *  - tenantId:        which coaching centre owns it (from the API key)
 *  - seq:             per-tenant, strictly increasing change number; the pull cursor
 *  - serverUpdatedAt: wall-clock time the seq was reserved (used for the settle window)
 *  - lastDeviceId:    which phone wrote it last (audit)
 * Client `updatedAt` drives last-write-wins; `seq` drives incremental pull.
 */
export const syncFields = {
  tenantId: { type: String, required: true },
  id: { type: String, required: true },
  createdAt: { type: Number, required: true },
  updatedAt: { type: Number, required: true },
  deleted: { type: Boolean, default: false },
  seq: { type: Number, required: true },
  serverUpdatedAt: { type: Date, required: true },
  lastDeviceId: { type: String },
} as const;

export function addSyncIndexes(schema: Schema) {
  schema.index({ tenantId: 1, id: 1 }, { unique: true });
  schema.index({ tenantId: 1, seq: 1 });
}

export const schemaOptions = { versionKey: false, minimize: false, strict: true } as const;

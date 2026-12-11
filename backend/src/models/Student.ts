import { Schema, model, models, type Model } from "mongoose";
import { addSyncIndexes, schemaOptions, syncFields } from "./common";

const StudentSchema = new Schema(
  {
    ...syncFields,
    batchId: { type: String, required: true },
    name: { type: String, required: true },
    rollNumber: Number,
    refCode: { type: String, required: true },
    guardianName: String,
    guardianPhone: String,
    studentPhone: { type: String, default: null },
    admissionDate: String,
    customDiscountPaisa: { type: Number, default: 0 },
    status: { type: String, enum: ["ACTIVE", "LEFT"], default: "ACTIVE" },
    leftDate: { type: String, default: null },
    notes: { type: String, default: "" },
  },
  schemaOptions,
);
addSyncIndexes(StudentSchema);
// The ref code is what guardians type into bKash/Nagad: it must identify exactly one student.
StudentSchema.index({ tenantId: 1, refCode: 1 }, { unique: true, partialFilterExpression: { deleted: false } });
StudentSchema.index({ tenantId: 1, batchId: 1 });

export const Student: Model<Record<string, unknown>> = models.Student ?? model("Student", StudentSchema, "students");

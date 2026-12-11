import { Schema, model, models, type Model } from "mongoose";
import { addSyncIndexes, schemaOptions, syncFields } from "./common";

const ExpenseSchema = new Schema(
  {
    ...syncFields,
    category: {
      type: String,
      enum: ["RENT", "UTILITIES", "PRINTING", "SNACKS", "SALARY", "TRANSPORT", "MARKETING", "OTHER"],
      required: true,
    },
    amountPaisa: { type: Number, required: true },
    spentOn: { type: String, required: true },
    note: { type: String, default: "" },
    paidTo: { type: String, default: "" },
  },
  schemaOptions,
);
addSyncIndexes(ExpenseSchema);
ExpenseSchema.index({ tenantId: 1, spentOn: -1 });

export const Expense: Model<Record<string, unknown>> = models.Expense ?? model("Expense", ExpenseSchema, "expenses");

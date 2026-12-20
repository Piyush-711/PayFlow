export type Role = 'ADMIN' | 'MERCHANT' | 'OPERATOR';

export type PaymentStatus = 'CREATED' | 'AUTHORIZED' | 'CAPTURED' | 'REFUNDED';

export interface UserProfile {
  id: string;
  email: string;
  fullName: string;
  role: Role;
  merchantId: string | null;
}

export interface AuthResponse {
  token: string;
  tokenType: string;
  expiresInMs: number;
  user: UserProfile;
}

export interface Payment {
  id: string;
  publicId: string;
  merchantId: string;
  customerEmail: string;
  customerName: string;
  amountCents: number;
  currency: string;
  status: PaymentStatus;
  allowedNextStates: PaymentStatus[];
  paymentMethodBrand: string;
  paymentMethodLast4: string;
  description: string | null;
  idempotencyKey: string | null;
  idempotencyReplayed: boolean;
  createdAt: string;
  authorizedAt: string | null;
  capturedAt: string | null;
  refundedAt: string | null;
  updatedAt: string;
}

export interface PaymentTransition {
  id: string;
  fromStatus: PaymentStatus | null;
  toStatus: PaymentStatus;
  actor: string;
  reason: string | null;
  createdAt: string;
}

export interface LedgerEntry {
  id: string;
  journalId: string;
  paymentId: string;
  accountCode: string;
  entryType: 'DEBIT' | 'CREDIT';
  amountCents: number;
  currency: string;
  createdAt: string;
}

export interface PaymentDetail {
  payment: Payment;
  transitions: PaymentTransition[];
  ledgerEntries: LedgerEntry[];
}

export interface PaymentSummaryMetrics {
  totalCount: number;
  createdCount: number;
  authorizedCount: number;
  capturedCount: number;
  refundedCount: number;
  grossVolumeCents: number;
  refundedVolumeCents: number;
  netVolumeCents: number;
  captureRatePercent: number;
}

export interface MerchantBalance {
  merchantId: string;
  currency: string;
  availableBalanceCents: number;
  pendingAuthorizationCents: number;
  totalCapturedCents: number;
  totalRefundedCents: number;
  cacheHit: boolean;
  lookupLatencyMs: number;
  computedAt: string;
}

export interface LedgerAccountSummary {
  id: string;
  code: string;
  merchantId: string | null;
  accountType: 'CLEARING' | 'LIABILITY' | 'REVENUE';
  currency: string;
  netBalanceCents: number;
}

export interface LedgerJournal {
  id: string;
  paymentId: string;
  eventType: string;
  description: string;
  createdAt: string;
  entries: LedgerEntry[];
}

export interface LedgerOverview {
  totalDebitsCents: number;
  totalCreditsCents: number;
  balanced: boolean;
  accounts: LedgerAccountSummary[];
  recentJournals: LedgerJournal[];
}

export interface KafkaEventLog {
  id: string;
  eventId: string;
  paymentId: string;
  eventType: string;
  topic: string;
  payload: string;
  status: 'PUBLISHED' | 'PROCESSED' | 'RETRYING' | 'DLQ' | 'REPLAYED';
  retryCount: number;
  lastError: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface EventPipelineStatus {
  totalEvents: number;
  processedCount: number;
  retryingCount: number;
  dlqCount: number;
  simulateFailureEnabled: boolean;
  events: KafkaEventLog[];
}

export interface ReconciliationDiscrepancy {
  id: string;
  paymentId: string | null;
  issueType: string;
  expectedCents: number;
  actualCents: number;
  details: string;
  resolved: boolean;
}

export interface ReconciliationRun {
  id: string;
  runAt: string;
  triggeredBy: string;
  totalPaymentsChecked: number;
  matchedCount: number;
  discrepancyCount: number;
  totalCapturedCents: number;
  totalRefundedCents: number;
  ledgerNetMerchantCents: number;
  status: 'MATCHED' | 'DISCREPANCY_FOUND';
  discrepancies: ReconciliationDiscrepancy[];
}

export interface ApiErrorPayload {
  timestamp?: string;
  status: number;
  code: string;
  message: string;
  errors?: Record<string, string>;
}

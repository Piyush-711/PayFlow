import {
  ApiErrorPayload,
  AuthResponse,
  EventPipelineStatus,
  KafkaEventLog,
  LedgerOverview,
  MerchantBalance,
  Payment,
  PaymentDetail,
  PaymentStatus,
  PaymentSummaryMetrics,
  ReconciliationRun,
  UserProfile,
} from '../types/payflow';

const TOKEN_STORAGE_KEY = 'payflow_jwt_token';

export class ApiRequestError extends Error {
  status: number;
  code: string;
  fieldErrors?: Record<string, string>;

  constructor(payload: ApiErrorPayload) {
    super(payload.message || 'Request failed');
    this.status = payload.status;
    this.code = payload.code || 'ERROR';
    this.fieldErrors = payload.errors;
  }
}

export function getStoredToken(): string | null {
  return localStorage.getItem(TOKEN_STORAGE_KEY);
}

export function setStoredToken(token: string | null) {
  if (token) {
    localStorage.setItem(TOKEN_STORAGE_KEY, token);
  } else {
    localStorage.removeItem(TOKEN_STORAGE_KEY);
  }
}

async function request<T>(
  path: string,
  options: RequestInit = {}
): Promise<{ data: T; headers: Headers; status: number }> {
  const token = getStoredToken();
  const headers = new Headers(options.headers);
  if (!headers.has('Content-Type') && options.body) {
    headers.set('Content-Type', 'application/json');
  }
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }

  const res = await fetch(`/api/v1${path}`, {
    ...options,
    headers,
  });

  if (!res.ok) {
    let payload: ApiErrorPayload = {
      status: res.status,
      code: 'HTTP_ERROR',
      message: res.statusText || 'Unexpected error',
    };
    try {
      const parsed = await res.json();
      payload = { ...payload, ...parsed };
    } catch {
      // ignore non-json error body
    }
    throw new ApiRequestError(payload);
  }

  const data = (await res.json()) as T;
  return { data, headers: res.headers, status: res.status };
}

export const api = {
  async login(email: string, password: string): Promise<AuthResponse> {
    const { data } = await request<AuthResponse>('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    });
    return data;
  },

  async register(email: string, password: string, fullName: string, merchantId?: string): Promise<AuthResponse> {
    const { data } = await request<AuthResponse>('/auth/register', {
      method: 'POST',
      body: JSON.stringify({ email, password, fullName, merchantId }),
    });
    return data;
  },

  async me(): Promise<UserProfile> {
    const { data } = await request<UserProfile>('/auth/me');
    return data;
  },

  async listPayments(status?: PaymentStatus): Promise<Payment[]> {
    const q = status ? `?status=${status}` : '';
    const { data } = await request<Payment[]>(`/payments${q}`);
    return data;
  },

  async getPaymentDetail(id: string): Promise<PaymentDetail> {
    const { data } = await request<PaymentDetail>(`/payments/${id}`);
    return data;
  },

  async getPaymentMetrics(): Promise<PaymentSummaryMetrics> {
    const { data } = await request<PaymentSummaryMetrics>('/payments/metrics');
    return data;
  },

  async createPayment(
    body: {
      customerEmail: string;
      customerName: string;
      amountCents: number;
      currency: string;
      paymentMethodBrand: string;
      paymentMethodLast4: string;
      description?: string;
      merchantId?: string;
    },
    idempotencyKey?: string
  ): Promise<{ payment: Payment; replayed: boolean; httpStatus: number }> {
    const headers: Record<string, string> = {};
    if (idempotencyKey) {
      headers['Idempotency-Key'] = idempotencyKey;
    }
    const { data, headers: resHeaders, status } = await request<Payment>('/payments', {
      method: 'POST',
      headers,
      body: JSON.stringify(body),
    });
    return {
      payment: data,
      replayed: resHeaders.get('X-Idempotency-Replayed') === 'true' || data.idempotencyReplayed,
      httpStatus: status,
    };
  },

  async transitionPayment(
    id: string,
    action: 'authorize' | 'capture' | 'refund',
    reason?: string,
    idempotencyKey?: string
  ): Promise<{ payment: Payment; replayed: boolean }> {
    const headers: Record<string, string> = {};
    if (idempotencyKey) {
      headers['Idempotency-Key'] = idempotencyKey;
    }
    const { data, headers: resHeaders } = await request<Payment>(`/payments/${id}/${action}`, {
      method: 'POST',
      headers,
      body: JSON.stringify({ reason }),
    });
    return {
      payment: data,
      replayed: resHeaders.get('X-Idempotency-Replayed') === 'true' || data.idempotencyReplayed,
    };
  },

  async getBalance(currency = 'USD'): Promise<MerchantBalance> {
    const { data } = await request<MerchantBalance>(`/ledger/balance?currency=${currency}`);
    return data;
  },

  async refreshBalance(currency = 'USD'): Promise<MerchantBalance> {
    const { data } = await request<MerchantBalance>(`/ledger/balance/refresh?currency=${currency}`, {
      method: 'POST',
    });
    return data;
  },

  async getLedgerOverview(): Promise<LedgerOverview> {
    const { data } = await request<LedgerOverview>('/ledger/overview');
    return data;
  },

  async getEventPipeline(): Promise<EventPipelineStatus> {
    const { data } = await request<EventPipelineStatus>('/ops/events');
    return data;
  },

  async setFailureSimulation(enabled: boolean): Promise<{ simulateFailureEnabled: boolean }> {
    const { data } = await request<{ simulateFailureEnabled: boolean }>(
      `/ops/events/simulate-failure?enabled=${enabled}`,
      { method: 'POST' }
    );
    return data;
  },

  async replayDlqEvent(logId: string): Promise<KafkaEventLog> {
    const { data } = await request<KafkaEventLog>(`/ops/events/${logId}/replay`, {
      method: 'POST',
    });
    return data;
  },

  async runReconciliation(): Promise<ReconciliationRun> {
    const { data } = await request<ReconciliationRun>('/ops/reconciliation/run', {
      method: 'POST',
    });
    return data;
  },

  async getReconciliationHistory(): Promise<ReconciliationRun[]> {
    const { data } = await request<ReconciliationRun[]>('/ops/reconciliation/history');
    return data;
  },
};

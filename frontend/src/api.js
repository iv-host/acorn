export async function getAllowance(accessToken) {
  const account = await request('/v1/allowance', accessToken);
  if (
    account?.currency !== 'USD'
    || !Number.isSafeInteger(account.balanceMinor)
    || !Array.isArray(account.transactions)
    || !account.transactions.every((transaction) => (
      typeof transaction.id === 'string'
      && Number.isSafeInteger(transaction.amountMinor)
      && transaction.amountMinor !== 0
      && typeof transaction.note === 'string'
      && typeof transaction.createdAt === 'string'
      && Number.isFinite(Date.parse(transaction.createdAt))
    ))
  ) {
    throw new Error('The account response is invalid.');
  }
  return account;
}

export async function createTransaction(accessToken, amountMinor, note) {
  return request('/v1/allowance/transactions', accessToken, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Idempotency-Key': crypto.randomUUID(),
    },
    body: JSON.stringify({ amountMinor, note }),
  });
}

export async function correctTransaction(accessToken, transactionId, amountMinor, note) {
  return request(`/v1/allowance/transactions/${encodeURIComponent(transactionId)}`, accessToken, {
    method: 'PATCH',
    headers: {
      'Content-Type': 'application/json',
      'Idempotency-Key': crypto.randomUUID(),
    },
    body: JSON.stringify({ amountMinor, note }),
  });
}

async function request(path, accessToken, options = {}) {
  const response = await fetch(path, {
    ...options,
    headers: {
      Authorization: `Bearer ${accessToken}`,
      ...options.headers,
    },
  });

  if (!response.ok) {
    let message = 'The request could not be completed.';
    try {
      const body = await response.json();
      message = body?.error?.message || message;
    } catch {
      // Keep the generic message when the server does not return the API error envelope.
    }
    throw new Error(message);
  }

  return response.json();
}

export function parseUsdAmount(value, { allowNegative = false } = {}) {
  const normalized = value.trim();
  const pattern = allowNegative ? /^-?\d+(?:\.\d{1,2})?$/ : /^\d+(?:\.\d{1,2})?$/;
  if (!pattern.test(normalized)) return null;

  const negative = normalized.startsWith('-');
  const [whole, fraction = ''] = (negative ? normalized.slice(1) : normalized).split('.');
  const minor = Number(whole) * 100 + Number(fraction.padEnd(2, '0'));
  if (!Number.isSafeInteger(minor) || minor === 0) return null;
  return negative ? -minor : minor;
}

export function formatUsd(amountMinor) {
  return new Intl.NumberFormat('en-US', {
    style: 'currency',
    currency: 'USD',
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(amountMinor / 100);
}

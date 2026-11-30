import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App, { AccountDashboard } from './App.jsx';
import { formatUsd, parseUsdAmount } from './api.js';
import { configureAuth } from './auth.js';

const authMocks = vi.hoisted(() => ({
  userManager: {
    getUser: vi.fn(),
    signinRedirectCallback: vi.fn(),
  },
  signIn: vi.fn(),
}));

vi.mock('./auth.js', async (importOriginal) => {
  const actual = await importOriginal();
  return {
    ...actual,
    userManager: authMocks.userManager,
    signIn: authMocks.signIn,
  };
});

const parent = {
  access_token: 'test-token',
  profile: { realm_access: { roles: ['parent'] } },
};
const child = {
  access_token: 'child-token',
  profile: { realm_access: { roles: ['child'] } },
};

const account = {
  currency: 'USD',
  balanceMinor: 1250,
  transactions: [{
    id: 'txn-1',
    amountMinor: 1250,
    note: 'Grade reward',
    createdAt: '2025-01-01T12:00:00Z',
  }],
};

beforeEach(() => {
  vi.clearAllMocks();
  window.history.replaceState({}, document.title, '/');
  configureAuth({
    authority: 'https://identity.example.test/realms/acorn',
    clientId: 'acorn',
    rolesClaim: 'realm_access.roles',
    parentRole: 'parent',
    childRole: 'child',
  });
});

describe('USD amount helpers', () => {
  it('converts dollars to signed integer cents without floating point rounding', () => {
    expect(parseUsdAmount('12.50')).toBe(1250);
    expect(parseUsdAmount('-0.01', { allowNegative: true })).toBe(-1);
    expect(parseUsdAmount('0')).toBeNull();
    expect(parseUsdAmount('1.234')).toBeNull();
    expect(formatUsd(-1250)).toBe('-$12.50');
  });
});

describe('App authentication', () => {
  it('automatically redirects to OIDC without showing a role selector', async () => {
    authMocks.userManager.getUser.mockResolvedValue(null);
    authMocks.signIn.mockResolvedValue(undefined);

    render(<App />);

    await waitFor(() => expect(authMocks.signIn).toHaveBeenCalledOnce());
    expect(screen.queryByRole('button', { name: /continue as/i })).not.toBeInTheDocument();
    expect(screen.getByLabelText('Loading sign-in')).toHaveTextContent('Redirecting to sign in');
  });

  it('selects the parent view from the signed-in role', async () => {
    authMocks.userManager.getUser.mockResolvedValue(parent);
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(jsonResponse(account));

    render(<App />);

    expect(await screen.findByRole('button', { name: 'Add money' })).toBeInTheDocument();
    expect(screen.getByText('PARENT VIEW')).toBeInTheDocument();
    vi.restoreAllMocks();
  });
});

describe('AccountDashboard', () => {
  it('shows parent-only controls only in the parent view', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(jsonResponse(account));

    render(<AccountDashboard user={child} onSignOut={vi.fn()} />);
    expect(await screen.findByText('Grade reward')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Your allowance' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add money' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Withdraw' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Edit Grade reward' })).not.toBeInTheDocument();
    expect(screen.queryByText('CHILD VIEW')).not.toBeInTheDocument();
    vi.restoreAllMocks();
  });

  it('does not expose a manual appearance toggle', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(jsonResponse(account));

    render(<AccountDashboard user={parent} onSignOut={vi.fn()} />);
    expect(await screen.findByText('Grade reward')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Your child’s balance' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /mode/i })).not.toBeInTheDocument();
    vi.restoreAllMocks();
  });

  it('rejects a zero amount without sending a mutation', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(jsonResponse(account));
    render(<AccountDashboard user={parent} onSignOut={vi.fn()} />);
    expect(await screen.findByText('Grade reward')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Add money' }));
    fireEvent.change(screen.getByLabelText('Amount (USD)'), { target: { value: '0' } });
    fireEvent.change(screen.getByLabelText('Note'), { target: { value: 'Allowance' } });
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Add money' }));

    expect(screen.getByRole('alert')).toHaveTextContent('Enter an amount greater than $0.00');
    expect(fetchMock).toHaveBeenCalledTimes(1);
    vi.restoreAllMocks();
  });

  it('reloads and displays persisted data after a successful transaction save', async () => {
    const updatedAccount = { ...account, balanceMinor: 1750 };
    const fetchMock = vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(jsonResponse(account))
      .mockResolvedValueOnce(jsonResponse({ currency: 'USD', balanceMinor: 1750 }))
      .mockResolvedValueOnce(jsonResponse(updatedAccount));

    render(<AccountDashboard user={parent} onSignOut={vi.fn()} />);
    expect(await screen.findByText('Grade reward')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Add money' }));
    fireEvent.change(screen.getByLabelText('Amount (USD)'), { target: { value: '5.00' } });
    fireEvent.change(screen.getByLabelText('Note'), { target: { value: 'Allowance' } });
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Add money' }));

    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(3));
    expect(await screen.findByText('$17.50')).toBeInTheDocument();
    expect(fetchMock.mock.calls[2][0]).toBe('/v1/allowance');
    vi.restoreAllMocks();
  });

  it('reloads persisted account data after a failed transaction save', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(jsonResponse(account))
      .mockResolvedValueOnce(jsonResponse({ error: { code: 'storage_unavailable', message: 'Save failed.' } }, 503))
      .mockResolvedValueOnce(jsonResponse(account));
    const cryptoDescriptor = Object.getOwnPropertyDescriptor(globalThis.crypto, 'randomUUID');
    Object.defineProperty(globalThis.crypto, 'randomUUID', { configurable: true, value: () => 'request-1' });

    try {
      render(<AccountDashboard user={parent} onSignOut={vi.fn()} />);
      expect(await screen.findByText('Grade reward')).toBeInTheDocument();

      fireEvent.click(screen.getByRole('button', { name: 'Add money' }));
      fireEvent.change(screen.getByLabelText('Amount (USD)'), { target: { value: '5.00' } });
      fireEvent.change(screen.getByLabelText('Note'), { target: { value: 'Allowance' } });
      fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Add money' }));

      expect(await screen.findByRole('alert')).toHaveTextContent('We couldn’t save that change.');
      await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(3));
      expect(fetchMock.mock.calls[2][0]).toBe('/v1/allowance');
    } finally {
      fetchMock.mockRestore();
      if (cryptoDescriptor) {
        Object.defineProperty(globalThis.crypto, 'randomUUID', cryptoDescriptor);
      } else {
        delete globalThis.crypto.randomUUID;
      }
    }
  });
});

function jsonResponse(body, status = 200) {
  return Promise.resolve({
    ok: status >= 200 && status < 300,
    status,
    json: async () => body,
  });
}

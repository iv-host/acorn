import { useEffect, useRef, useState } from 'react';
import { createTransaction, correctTransaction, formatUsd, getAllowance, parseUsdAmount } from './api.js';
import { hasAllowanceRole, isParent, signIn, signOut, userManager } from './auth.js';

export default function App() {
  const [user, setUser] = useState(null);
  const [authLoading, setAuthLoading] = useState(true);
  const [authError, setAuthError] = useState('');
  const callbackHandled = useRef(false);

  useEffect(() => {
    let active = true;

    async function initializeAuth() {
      let redirecting = false;
      try {
        if (window.location.pathname === '/auth/callback' && !callbackHandled.current) {
          callbackHandled.current = true;
          await userManager.signinRedirectCallback();
          window.history.replaceState({}, document.title, '/');
        }
        const signedInUser = await userManager.getUser();
        if (signedInUser && !signedInUser.expired) {
          if (active) setUser(signedInUser);
        } else {
          redirecting = true;
          await signIn();
        }
      } catch {
        redirecting = false;
        if (active) setAuthError('Sign-in could not be completed. Please try again.');
      } finally {
        if (active && !redirecting) setAuthLoading(false);
      }
    }

    initializeAuth();
    return () => {
      active = false;
    };
  }, []);

  if (authLoading) {
    return <main className="auth-loading" aria-label="Loading sign-in">Redirecting to sign in…</main>;
  }

  if (!user) {
    return (
      <SignInError
        error={authError}
        onRetry={async () => {
          setAuthLoading(true);
          setAuthError('');
          try {
            await signIn();
          } catch {
            setAuthError('Sign-in could not be started. Please try again.');
            setAuthLoading(false);
          }
        }}
      />
    );
  }

  if (!hasAllowanceRole(user)) {
    return (
      <main className="access-denied">
        <Brand />
        <h1>Account access unavailable</h1>
        <p>This account does not have an allowance parent or child role.</p>
        <button className="button button-secondary" onClick={() => signOut()}>Sign out</button>
      </main>
    );
  }

  return <AccountDashboard user={user} onSignOut={() => signOut()} />;
}

export function AccountDashboard({ user, onSignOut }) {
  const parent = isParent(user);
  const [account, setAccount] = useState(null);
  const [loadError, setLoadError] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [dialog, setDialog] = useState(null);
  const [toast, setToast] = useState('');

  async function loadAccount() {
    setLoading(true);
    setLoadError(false);
    try {
      const current = await getAllowance(user.access_token);
      setAccount(current);
      return true;
    } catch {
      setAccount(null);
      setLoadError(true);
      return false;
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    loadAccount();
  }, [user.access_token]);

  useEffect(() => {
    if (!toast) return undefined;
    const timer = window.setTimeout(() => setToast(''), 5000);
    return () => window.clearTimeout(timer);
  }, [toast]);

  async function submitMutation({ amountMinor, note, transactionId }) {
    setDialog(null);
    setSaving(true);
    let mutationFailed = false;
    try {
      if (transactionId) {
        await correctTransaction(user.access_token, transactionId, amountMinor, note);
      } else {
        await createTransaction(user.access_token, amountMinor, note);
      }
    } catch {
      mutationFailed = true;
    } finally {
      const refreshed = await loadAccount();
      if (mutationFailed && refreshed) {
        setToast('We couldn’t save that change. Your account has been refreshed.');
      } else {
        setToast('');
      }
      setSaving(false);
    }
  }

  return (
    <main className="app-shell">
      <div className="page">
        <header className="account-header">
          <div className="brand-group">
            <Brand />
            <div>
              <h1>Allowance account</h1>
              <p>A shared account for growing independence.</p>
            </div>
          </div>
          <div className="header-actions">
            {parent && <span className="role-chip">PARENT VIEW</span>}
            <button className="sign-out-button" type="button" onClick={onSignOut}>Sign out</button>
          </div>
        </header>

        {toast && (
          <div className="toast" role="alert">
            <span>{toast}</span>
            <button type="button" aria-label="Dismiss notification" onClick={() => setToast('')}>×</button>
          </div>
        )}

        {loadError ? (
          <section className="load-error" role="alert">
            <span className="error-mark" aria-hidden="true">!</span>
            <h2>We couldn’t load your account</h2>
            <p>Your account data isn’t available right now. Refresh the page to try again.</p>
            <button type="button" className="button button-primary" onClick={() => window.location.reload()}>
              Refresh page
            </button>
          </section>
        ) : (
          <>
            <div className="dashboard-grid">
              <section className="balance-card" aria-label="Account balance">
                <span className="eyebrow">ACCOUNT BALANCE</span>
                <h2>{parent ? 'Your child’s balance' : 'Your allowance'}</h2>
                <p className={`balance-amount ${account?.balanceMinor < 0 ? 'is-negative' : ''}`}>
                  {account ? formatUsd(account.balanceMinor) : '—'}
                </p>
                <span className="balance-caption">{loading ? 'Updating balance…' : 'Current balance'}</span>
                {parent ? (
                  <div className="balance-actions">
                    <button className="button button-primary" type="button" onClick={() => setDialog({ mode: 'deposit' })} disabled={saving}>
                      Add money
                    </button>
                    <button className="button button-dark-outline" type="button" onClick={() => setDialog({ mode: 'withdrawal' })} disabled={saving}>
                      Withdraw
                    </button>
                  </div>
                ) : null}
              </section>

              <section className="activity-card" aria-labelledby="activity-title">
                <div className="activity-heading">
                  <h2 id="activity-title">Recent activity</h2>
                  <p>Deposits, withdrawals, and notes</p>
                </div>
                {loading && !account ? (
                  <p className="activity-message" role="status">Loading transactions…</p>
                ) : account?.transactions?.length ? (
                  <ol className="transaction-list">
                    {account.transactions.map((transaction) => (
                      <li className="transaction" key={transaction.id}>
                        <div className="transaction-copy">
                          <strong>{transaction.note}</strong>
                          <time dateTime={transaction.createdAt}>{formatDate(transaction.createdAt)}</time>
                        </div>
                        <strong className={`transaction-amount ${transaction.amountMinor > 0 ? 'positive' : ''}`}>
                          {transaction.amountMinor > 0 ? '+' : ''}{formatUsd(transaction.amountMinor)}
                        </strong>
                        {parent && (
                          <button
                            type="button"
                            className="edit-button"
                            onClick={() => setDialog({ mode: 'edit', transaction })}
                            disabled={saving}
                            aria-label={`Edit ${transaction.note}`}
                          >
                            Edit
                          </button>
                        )}
                      </li>
                    ))}
                  </ol>
                ) : (
                  <div className="empty-activity">
                    <span className="empty-icon" aria-hidden="true">↗</span>
                    <strong>No transactions yet</strong>
                    <span>Your account activity will show up here.</span>
                  </div>
                )}
              </section>
            </div>
            <footer className="page-footer">USD account · All amounts shown in dollars</footer>
          </>
        )}

        {dialog && (
          <TransactionDialog
            key={`${dialog.mode}-${dialog.transaction?.id || ''}`}
            dialog={dialog}
            busy={saving}
            onCancel={() => setDialog(null)}
            onSubmit={submitMutation}
          />
        )}
      </div>
    </main>
  );
}

function SignInError({ error, onRetry }) {
  return (
    <main className="auth-page">
      <section className="auth-card">
        <Brand />
        <p className="eyebrow">ACORN ALLOWANCE</p>
        <h1>Sign in unavailable</h1>
        <p className="auth-description">We couldn’t redirect you to your identity provider.</p>
        {error && <p className="form-error" role="alert">{error}</p>}
        <button className="button button-primary" type="button" onClick={onRetry}>
          Try again
        </button>
      </section>
    </main>
  );
}

function TransactionDialog({ dialog, busy, onCancel, onSubmit }) {
  const transaction = dialog.transaction;
  const isEdit = dialog.mode === 'edit';
  const [amount, setAmount] = useState(() => (
    isEdit ? (transaction.amountMinor / 100).toFixed(2) : ''
  ));
  const [note, setNote] = useState(() => transaction?.note || '');
  const [validationMessage, setValidationMessage] = useState('');
  const titles = {
    deposit: 'Add money',
    withdrawal: 'Withdraw money',
    edit: 'Edit transaction',
  };
  const actionLabels = {
    deposit: 'Add money',
    withdrawal: 'Withdraw money',
    edit: 'Save changes',
  };

  function handleSubmit(event) {
    event.preventDefault();
    const amountMinor = parseUsdAmount(amount, { allowNegative: isEdit });
    if (amountMinor === null) {
      setValidationMessage(isEdit
        ? 'Enter a non-zero amount with up to two decimal places. Use a minus sign for a withdrawal.'
        : 'Enter an amount greater than $0.00 with up to two decimal places.');
      return;
    }
    if (!note.trim()) {
      setValidationMessage('Add a note for this transaction.');
      return;
    }
    const signedAmount = dialog.mode === 'withdrawal' ? -Math.abs(amountMinor) : amountMinor;
    onSubmit({
      amountMinor: signedAmount,
      note: note.trim(),
      transactionId: transaction?.id,
    });
  }

  return (
    <div className="dialog-backdrop" role="presentation" onMouseDown={(event) => {
      if (event.target === event.currentTarget && !busy) onCancel();
    }}>
      <section className="dialog" role="dialog" aria-modal="true" aria-labelledby="dialog-title">
        <button className="dialog-close" type="button" onClick={onCancel} aria-label="Close dialog" disabled={busy}>×</button>
        <span className="eyebrow">{isEdit ? 'CORRECT A MISTAKE' : 'ACCOUNT UPDATE'}</span>
        <h2 id="dialog-title">{titles[dialog.mode]}</h2>
        <p className="dialog-description">
          {isEdit
            ? 'Update the signed amount and note. The correction will be recorded.'
            : 'Enter an amount and a note for the account history.'}
        </p>
        <form onSubmit={handleSubmit}>
          <label htmlFor="transaction-amount">{isEdit ? 'Signed amount (USD)' : 'Amount (USD)'}</label>
          <div className="amount-input">
            <span aria-hidden="true">{isEdit ? '±' : '$'}</span>
            <input
              id="transaction-amount"
              type="text"
              inputMode="decimal"
              autoComplete="off"
              placeholder={isEdit ? '-12.50 or 12.50' : '0.00'}
              value={amount}
              onChange={(event) => setAmount(event.target.value)}
              aria-describedby={validationMessage ? 'form-error' : undefined}
              autoFocus
            />
          </div>
          {isEdit && <span className="field-hint">Use a minus sign for a withdrawal.</span>}
          <label htmlFor="transaction-note">Note</label>
          <textarea
            id="transaction-note"
            rows="3"
            maxLength="500"
            placeholder="What is this transaction for?"
            value={note}
            onChange={(event) => setNote(event.target.value)}
          />
          {validationMessage && <p id="form-error" className="form-error" role="alert">{validationMessage}</p>}
          <div className="dialog-actions">
            <button className="button button-secondary" type="button" onClick={onCancel} disabled={busy}>Cancel</button>
            <button className="button button-primary" type="submit" disabled={busy}>
              {busy ? 'Saving…' : actionLabels[dialog.mode]}
            </button>
          </div>
        </form>
      </section>
    </div>
  );
}

function Brand() {
  return (
    <div className="brand">
      <span className="brand-mark" aria-hidden="true">a</span>
      <span>acorn</span>
    </div>
  );
}

function formatDate(value) {
  return new Intl.DateTimeFormat('en-US', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

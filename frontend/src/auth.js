import { UserManager, WebStorageStateStore } from 'oidc-client-ts';

const authority = import.meta.env.VITE_OIDC_AUTHORITY || 'http://localhost:8180/realms/allowance';
const clientId = import.meta.env.VITE_OIDC_CLIENT_ID || 'allowance-web';
const rolesClaim = import.meta.env.VITE_OIDC_ROLES_CLAIM || 'realm_access.roles';
const parentRole = import.meta.env.VITE_OIDC_PARENT_ROLE || 'parent';
const childRole = import.meta.env.VITE_OIDC_CHILD_ROLE || 'child';
const redirectUri = `${window.location.origin}/auth/callback`;

export const userManager = new UserManager({
  authority,
  client_id: clientId,
  redirect_uri: redirectUri,
  post_logout_redirect_uri: window.location.origin,
  response_type: 'code',
  scope: 'openid',
  userStore: new WebStorageStateStore({ store: window.sessionStorage }),
  loadUserInfo: false,
});

export function signIn() {
  return userManager.signinRedirect({ scope: 'openid' });
}

export function signOut() {
  return userManager.signoutRedirect();
}

export function isParent(user) {
  return rolesFor(user).includes(parentRole);
}

export function hasAllowanceRole(user) {
  const roles = rolesFor(user);
  return roles.includes(parentRole) || roles.includes(childRole);
}

function rolesFor(user) {
  const idTokenRoles = claimValue(user?.profile, rolesClaim);
  if (Array.isArray(idTokenRoles)) return idTokenRoles;

  try {
    const encoded = user.access_token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    const payload = encoded + '='.repeat((4 - encoded.length % 4) % 4);
    const bytes = Uint8Array.from(window.atob(payload), (character) => character.charCodeAt(0));
    const decoded = JSON.parse(new TextDecoder().decode(bytes));
    const accessTokenRoles = claimValue(decoded, rolesClaim);
    return Array.isArray(accessTokenRoles) ? accessTokenRoles : [];
  } catch {
    return [];
  }
}

function claimValue(payload, path) {
  return path.split('.').reduce((value, segment) => value?.[segment], payload);
}

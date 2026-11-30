import { UserManager, WebStorageStateStore } from 'oidc-client-ts';

export let userManager;

let rolesClaim;
let parentRole;
let childRole;

export function configureAuth(config) {
  rolesClaim = config.rolesClaim;
  parentRole = config.parentRole;
  childRole = config.childRole;

  userManager = new UserManager({
    authority: config.authority,
    client_id: config.clientId,
    redirect_uri: `${window.location.origin}/auth/callback`,
    post_logout_redirect_uri: window.location.origin,
    response_type: 'code',
    scope: 'openid',
    userStore: new WebStorageStateStore({ store: window.sessionStorage }),
    loadUserInfo: false,
  });
}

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
  if (!rolesClaim) throw new Error('OIDC runtime configuration has not been loaded.');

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

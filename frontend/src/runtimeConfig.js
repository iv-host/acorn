export async function loadRuntimeConfig() {
  const response = await fetch('/runtime-config', { cache: 'no-store' });
  if (!response.ok) {
    throw new Error(`Runtime configuration request failed (${response.status}).`);
  }

  let config;
  try {
    config = await response.json();
  } catch {
    throw new Error('Runtime configuration response was not valid JSON.');
  }

  return validateRuntimeConfig(config);
}

export function validateRuntimeConfig(config) {
  if (!config || typeof config !== 'object' || Array.isArray(config)) {
    throw new Error('Runtime configuration must be an object.');
  }

  const { authority, clientId, rolesClaim, parentRole, childRole } = config;
  let issuer;
  try {
    issuer = new URL(authority);
  } catch {
    throw new Error('OIDC authority must be an absolute HTTP or HTTPS URL.');
  }

  if (!['http:', 'https:'].includes(issuer.protocol) || !issuer.hostname) {
    throw new Error('OIDC authority must be an absolute HTTP or HTTPS URL.');
  }
  if (authority !== authority.trim() || issuer.username || issuer.password || issuer.search || issuer.hash) {
    throw new Error('OIDC authority must be an absolute HTTP or HTTPS URL without credentials, query, or fragment.');
  }
  if (typeof clientId !== 'string' || !clientId.trim()) {
    throw new Error('OIDC client ID is required.');
  }
  if (typeof rolesClaim !== 'string' || !rolesClaim.trim()
      || rolesClaim.split('.').some((segment) => !segment.trim())) {
    throw new Error('OIDC roles claim must be a non-empty dotted claim path.');
  }
  if (typeof parentRole !== 'string' || !parentRole.trim()
      || typeof childRole !== 'string' || !childRole.trim()
      || parentRole.trim() === childRole.trim()) {
    throw new Error('OIDC parent and child roles are required.');
  }

  return { authority, clientId: clientId.trim(), rolesClaim, parentRole: parentRole.trim(), childRole: childRole.trim() };
}

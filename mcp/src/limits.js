// Output size limits for MCP tool and resource results.
//
// IBM i responses can be arbitrarily large (a table page, a long server list),
// and everything returned here ends up in an AI context window. Truncating
// keeps a single call from flooding the context; the marker tells the model
// that data is missing so it can narrow the query instead of assuming the end.

export const MAX_TEXT_LENGTH = 20_000;

/**
 * Truncates `text` to at most `maxLength` characters and appends a marker with
 * the original length. Returns `text` unchanged when it already fits.
 *
 * A surrogate pair is never split: if the cut would land between the two code
 * units of an emoji, one more code unit is dropped.
 */
export function truncateText(text, maxLength = MAX_TEXT_LENGTH) {
  const value = typeof text === "string" ? text : String(text ?? "");
  if (!Number.isFinite(maxLength) || maxLength < 0 || value.length <= maxLength) {
    return value;
  }

  let cut = Math.floor(maxLength);
  const last = value.charCodeAt(cut - 1);
  if (last >= 0xd800 && last <= 0xdbff) {
    cut -= 1;
  }

  return `${value.slice(0, cut)}…（已截断，共 ${value.length} 字符）`;
}

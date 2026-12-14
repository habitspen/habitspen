/**
 * The account's initials for the side rail: the first letters of the first two
 * words of the name ("Sharjeel Asif" -> "SA"), or the email's first letter when
 * there is no name. "" while neither is known.
 */
export function initialsOf(
  name: string | null | undefined,
  email: string | null | undefined,
): string {
  const words = (name ?? "").trim().split(/\s+/).filter(Boolean);
  const letters = words
    .slice(0, 2)
    .map((word) => Array.from(word)[0] ?? "")
    .join("");
  if (letters) return letters.toLocaleUpperCase();
  const first = Array.from((email ?? "").trim())[0] ?? "";
  return first.toLocaleUpperCase();
}

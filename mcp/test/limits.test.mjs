// Unit tests for output truncation. Run with: npm test
import test from "node:test";
import assert from "node:assert/strict";
import { MAX_TEXT_LENGTH, truncateText } from "../src/limits.js";

test("short text is returned unchanged", () => {
  assert.equal(truncateText("hello"), "hello");
});

test("text exactly at the limit is not marked as truncated", () => {
  const text = "x".repeat(10);
  assert.equal(truncateText(text, 10), text);
});

test("text over the limit is cut and marked with the original length", () => {
  const text = "abcdef";
  assert.equal(truncateText(text, 3), "abc…（已截断，共 6 字符）");
});

test("default limit is 20000 characters", () => {
  assert.equal(MAX_TEXT_LENGTH, 20_000);
  const text = "x".repeat(MAX_TEXT_LENGTH + 1);
  const result = truncateText(text);
  assert.ok(result.startsWith("x".repeat(MAX_TEXT_LENGTH)));
  assert.ok(result.endsWith("…（已截断，共 20001 字符）"));
});

test("a surrogate pair is never split", () => {
  const text = "aaaa😀"; // 4 code units + a 2 code-unit emoji
  const result = truncateText(text, 5);
  assert.equal(result, "aaaa…（已截断，共 6 字符）");
  assert.ok(!result.includes("\ud83d")); // no lone high surrogate
});

test("non-string input is coerced", () => {
  assert.equal(truncateText(null), "");
  assert.equal(truncateText(42), "42");
});

test("a non-finite or negative limit disables truncation", () => {
  const text = "abcdef";
  assert.equal(truncateText(text, Number.POSITIVE_INFINITY), text);
  assert.equal(truncateText(text, -1), text);
});

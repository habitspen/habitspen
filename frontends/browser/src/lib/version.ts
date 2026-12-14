/**
 * This app's version, sent with every API request (header X-Habits-Client).
 * The server answers versions older than its minimum with 426 "Update
 * required" (backend/app/versions.py). Keep it the same as "version" in
 * package.json; version.test.ts fails otherwise.
 */
export const APP_VERSION = "2.0.0";

export const CLIENT_NAME = `web/${APP_VERSION}`;

/** The words the phone app uses too, with the web's own way to update. */
export const UPDATE_REQUIRED = {
  title: "Update required",
  message: "Reload the page to get the latest version of Habits Pen.",
};

/** Fired on window when the server says this page is out of date. */
export const OUTDATED_EVENT = "habits:outdated";

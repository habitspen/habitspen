package com.habitspen.core.syncprotocol

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What `GET /auth/features` answers. */
@Serializable
public data class ServerFeatures(
    /** Whether new accounts can be made there. */
    val signup: Boolean = false,
    /** Whether it can send emails. */
    val email: Boolean = false,
)

/** What `POST /auth/login` is sent. */
// Reason: EncodeDefault is the only way to leave an empty `device_id` out.
@OptIn(ExperimentalSerializationApi::class)
@Serializable
public class LogInBody(
    /** The account's address. */
    public val email: String,
    /** Its password. */
    public val password: String,
    /** What the account's list of devices shows. */
    @SerialName("device_name") public val deviceName: String,
    /** This phone's own ID, the same at every log-in. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    @SerialName("device_id")
    public val deviceId: String = "",
) {
    /** Which kind of app asks. */
    public val platform: String = "android"
}

/** What a log-in answers. */
@Serializable
public class LogInReply(
    /** This phone's secret; the web gets a cookie in its place. */
    public val token: String,
    /** The account. */
    public val user: UserWire,
)

/** The account as the server has it. */
@Serializable
public data class UserWire(
    /** Its number. */
    val id: Long,
    /** Its address. */
    val email: String,
    /** The person's name, may be empty. */
    @SerialName("display_name") val displayName: String = "",
    /** Whether a log-in on a new device is told by email; null from a server that doesn't say. */
    @SerialName("sign_in_emails") val signInEmails: Boolean? = null,
)

/** What `POST /auth/signup` is sent. */
// Reason: EncodeDefault is the only way to leave `main_journal_id` out for someone who isn't a guest.
@OptIn(ExperimentalSerializationApi::class)
@Serializable
public class SignUpBody(
    /** The new account's address. */
    public val email: String,
    /** Its password. */
    public val password: String,
    /** The person's name, may be empty. */
    @SerialName("display_name") public val displayName: String,
    /** A guest's own main journal, which becomes the account's. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    @SerialName("main_journal_id")
    public val mainJournalId: String? = null,
)

/** A body with an address alone. */
@Serializable
public class EmailBody(
    /** The address. */
    public val email: String,
)

/** What `POST /auth/password/code` is sent. */
@Serializable
public class CodeBody(
    /** The account's address. */
    public val email: String,
    /** The code from the email. */
    public val code: String,
)

/** What a right code answers. */
@Serializable
public class TicketReply(
    /** Allows one new password; it is no session. */
    public val token: String,
)

/** What `POST /auth/password/reset` is sent. */
@Serializable
public class ResetBody(
    /** What the right code gave. */
    public val token: String,
    /** The new password. */
    @SerialName("new_password") public val newPassword: String,
)

/** A new name for the account. */
@Serializable
public class NameBody(
    /** The name. */
    @SerialName("display_name") public val displayName: String,
)

/** Turns the emails about new devices on or off. */
@Serializable
public class SignInEmailsBody(
    /** On or off. */
    @SerialName("sign_in_emails") public val signInEmails: Boolean,
)

/** What `POST /auth/password` is sent. */
@Serializable
public class PasswordChangeBody(
    /** The password until now. */
    @SerialName("current_password") public val currentPassword: String,
    /** The new one. */
    @SerialName("new_password") public val newPassword: String,
)

/** What `POST /auth/email` is sent. */
@Serializable
public class EmailChangeBody(
    /** The new address. */
    @SerialName("new_email") public val newEmail: String,
    /** The account's password. */
    public val password: String,
)

/** A body with the password alone. */
@Serializable
public class PasswordBody(
    /** The password. */
    public val password: String,
)

/** A device that is signed in to the account. */
@Serializable
public data class DeviceWire(
    /** The sign-in's ID. */
    val id: String,
    /** The device's name. */
    @SerialName("device_name") val deviceName: String,
    /** `android`, `web` or `other`. */
    val platform: String,
    /** When it was last here, in UTC milliseconds. */
    @SerialName("last_used_at") val lastUsedAt: Long,
    /** True for this phone. */
    val current: Boolean,
)

/** Something that happened in the account. */
@Serializable
public data class ActivityWire(
    /** Its number. */
    val id: Long,
    /** When, in UTC milliseconds. */
    val at: Long,
    /** What kind of thing. */
    val kind: String = "",
    /** The server's words for it. */
    val title: String = "Account activity",
    /** The device it came from. */
    val device: String = "",
    /** The address it came from. */
    val ip: String = "",
    /** True when this phone did it. */
    val current: Boolean = false,
)

/** One page of Recent activity, newest first. */
@Serializable
public data class ActivityPage(
    /** What happened. */
    val items: List<ActivityWire>,
    /** Whether there is more. */
    val more: Boolean = false,
)

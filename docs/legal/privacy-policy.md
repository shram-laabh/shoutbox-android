<!--
DRAFT for the owner to review. Fill in the [BRACKETED] parts before publishing.
Written from what the app and backend actually do on 2026-12-25 (app main after PR #80, backend 799ed46).
If what the app collects changes, update this page AND the Play Console Data safety form.
-->

# Shoutbox Privacy Policy

**Effective date:** [DATE]

Shoutbox is a chat app for people in the same area. This policy explains what information Shoutbox collects, why,
who it is shared with, how long it is kept, and how you can delete it. Shoutbox is made by [DEVELOPER NAME]
("we"). Contact: [CONTACT EMAIL].

## What we collect and why

| Information | Why | Kept |
|---|---|---|
| **Phone number** | To sign you in and keep one account per person. Verified by a one-time SMS code. | Until you delete your account |
| **Username** | Shown to other users next to your messages. You choose it, and it can't be changed. | Until you delete your account |
| **Location** (precise, from your phone) | To find your area ("zone") and show the channels there. Read only while the app is open, never in the background. Other users see only that you are in the same area, never your location. | Your most recent location is stored with your account and replaced at each sign-in |
| **Messages you send** (text, and the message you reply to) | To deliver them to the people in the channel. | On our server for up to 24 hours (at most the latest 200 per channel), then deleted |
| **Channels** you create or join, and moderation actions (mutes, removals, votes to mute) | To run channels and their moderation. | A custom channel ends when its creator deletes it or 4 hours after its last message; memberships and mutes end with the channel or the mute |
| **Notification token** (an ID from Google's Firebase Cloud Messaging) | To send you notifications of new messages while the app is closed. | Until you sign out or delete your account |
| **Sign-in session** | To keep you signed in. Stored on your phone, encrypted, and excluded from backups. | 30 days from last use, or until you sign out |

**On your phone only:** received messages (up to the newest 10,000), the channel list, and your list of blocked users.
These are not sent to us, and they are deleted from the phone when you sign out or uninstall the app.

We do **not** collect your contacts, photos, files or microphone, we show no ads, and we don't use analytics or
advertising trackers. We don't sell your information.

## Who we share it with

- **Other Shoutbox users** see your username, your messages, and the channels you created. Messages are visible to
  everyone in the channel, including people who join later while the message is still kept (up to 24 hours).
- **Google (Firebase).** Firebase Authentication sends the SMS code and verifies your phone number. Firebase Cloud
  Messaging delivers notifications, which include the channel name, the sender's username and the message text.
  Google processes this data under its own privacy policy: https://policies.google.com/privacy
- **Hosting:** our server runs at [HOSTING PROVIDER, COUNTRY].
- **When the law requires it**, for example a valid request from law enforcement in India.

## Security

Connections between the app and our server are encrypted (TLS). Sign-in tokens are stored on our server only as
one-way hashes. No method of storage or transmission is completely secure, but we work to protect your information.

## Deleting your account

You can delete your account in the app under [MENU PATH, e.g. ⋮ → Delete account], or by asking at
[ACCOUNT DELETION WEB PAGE URL] or [CONTACT EMAIL] from the phone number of the account.

When you delete your account we delete your phone number, username, location, notification token and sign-in
sessions, and your channel memberships. Messages you sent are deleted with the rest of the 24-hour history.
[ANY DATA KEPT LONGER, AND WHY, e.g. for abuse reports — or "Nothing is kept."]

## Children

Shoutbox is not meant for children under [18]. We don't knowingly collect information from children. If you believe a
child has created an account, contact us and we will delete it.

## Changes to this policy

If we change this policy, we will update the effective date above and, for important changes, tell you in the app.

## Contact

[DEVELOPER NAME] · [CONTACT EMAIL] · [POSTAL ADDRESS, if you want to list one]

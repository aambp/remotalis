package com.freerdp.freerdpcore.presentation;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.WindowManager;

import com.freerdp.freerdpcore.application.GlobalApp;

/**
 * Intents for session windows. Every session runs in its own task (document), so
 * open sessions show up as separate cards in Recents. Kept out of SessionActivity so
 * callers don't need AppCompat on their classpath.
 */
public final class SessionIntents
{
	private SessionIntents()
	{
	}

	/** Desktop scale choices in percent; 0 = automatic by screen density. */
	public static final int[] SCALE_OPTIONS = { 0, 100, 125, 150, 175, 200, 250 };

	private static final String PREFS = "session_ui";
	private static final String PREF_SCALE = "desktop_scale";
	private static final String PREF_CHECK_CERTIFICATES = "check_certificates";
	private static final String PREF_KEEP_SCREEN_ON = "keep_screen_on";
	private static final String PREF_HIDE_CONTENT = "hide_content";

	/** Whether RDP and VNC server certificates are checked; off accepts any. */
	public static boolean isCheckCertificates(Context context)
	{
		return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
		    .getBoolean(PREF_CHECK_CERTIFICATES, true);
	}

	public static void setCheckCertificates(Context context, boolean check)
	{
		context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
		    .edit()
		    .putBoolean(PREF_CHECK_CERTIFICATES, check)
		    .apply();
	}

	/** Whether the screen stays on while a session window is open. */
	public static boolean isKeepScreenOn(Context context)
	{
		return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
		    .getBoolean(PREF_KEEP_SCREEN_ON, false);
	}

	public static void setKeepScreenOn(Context context, boolean on)
	{
		context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
		    .edit()
		    .putBoolean(PREF_KEEP_SCREEN_ON, on)
		    .apply();
	}

	/** Whether session windows are kept out of screenshots, recordings and Recents. */
	public static boolean isHideContent(Context context)
	{
		return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
		    .getBoolean(PREF_HIDE_CONTENT, true);
	}

	public static void setHideContent(Context context, boolean hide)
	{
		context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
		    .edit()
		    .putBoolean(PREF_HIDE_CONTENT, hide)
		    .apply();
	}

	/** Called by every session window before it shows anything. */
	public static void applyHideContent(Activity activity)
	{
		if (isHideContent(activity))
			activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
	}

	/** The desktop scale used for every session, also changed from the session menu. */
	public static int getDesktopScale(Context context)
	{
		return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(PREF_SCALE, 0);
	}

	public static void setDesktopScale(Context context, int percent)
	{
		context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
		    .edit()
		    .putInt(PREF_SCALE, percent)
		    .apply();
	}

	/**
	 * Opens a session window for the connection identified by {@code tag} (a non-secret
	 * URI), or brings its existing window to the front.
	 */
	public static Intent reopen(Context context, String tag)
	{
		Intent intent = new Intent(context, SessionActivity.class);
		intent.setData(Uri.parse(tag));
		intent.addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT | Intent.FLAG_ACTIVITY_NEW_TASK);
		return intent;
	}

	/**
	 * Starts a new session. The connection URI carries the password, so it is handed
	 * over in memory: Android keeps document intents in Recents.
	 */
	public static Intent connect(Context context, String tag, Uri connectUri)
	{
		Intent intent = reopen(context, tag);
		intent.putExtra(SessionActivity.PARAM_PENDING_CONNECTION,
		                GlobalApp.putPendingConnection(connectUri));
		return intent;
	}
}

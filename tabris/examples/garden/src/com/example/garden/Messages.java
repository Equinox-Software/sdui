package com.example.garden;

import org.eclipse.osgi.util.NLS;

public class Messages extends NLS {
  private static final String BUNDLE_NAME = "com.example.garden.messages";
  public static String title;
  public static String water;
  public static String remind;
  public static String potSize;
  static {
    NLS.initializeMessages(BUNDLE_NAME, Messages.class);
  }
}

package com.lumacontrol.aspiradora;

/** Only picks the language, before any phrase is read. */
public class App extends android.app.Application {
    @Override protected void attachBaseContext(android.content.Context c) { super.attachBaseContext(c); L.init(this); }
}

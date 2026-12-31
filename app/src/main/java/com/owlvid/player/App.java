package com.owlvid.player;

import android.app.Application;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        L.init(this);
        Ui.init(this);
        FileActions.start(this);
    }
}

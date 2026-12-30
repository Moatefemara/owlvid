package com.owlvid.player;

import android.app.Application;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Ui.init(this);
        FileActions.start(this);
    }
}

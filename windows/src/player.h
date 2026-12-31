// المشغّل: بيلف محرّك mpv ويقدّمه للواجهة.
#pragma once
#include <QElapsedTimer>
#include <QObject>
#include <QPointer>
#include <QQuickFramebufferObject>
#include <QStringList>
#include <QTimer>
#include <QVariant>
#include <mpv/client.h>

class Store;

class Player : public QObject {
    Q_OBJECT
    Q_PROPERTY(QString path READ path NOTIFY fileChanged)
    Q_PROPERTY(QString name READ name NOTIFY fileChanged)
    Q_PROPERTY(bool active READ active NOTIFY fileChanged)
    Q_PROPERTY(bool loading READ loading NOTIFY stateChanged)
    Q_PROPERTY(bool paused READ paused NOTIFY stateChanged)
    Q_PROPERTY(bool ended READ ended NOTIFY stateChanged)
    Q_PROPERTY(bool hasVideo READ hasVideo NOTIFY stateChanged)
    Q_PROPERTY(QString error READ error NOTIFY stateChanged)
    Q_PROPERTY(double position READ position NOTIFY positionChanged)
    Q_PROPERTY(double duration READ duration NOTIFY positionChanged)
    Q_PROPERTY(int volume READ volume WRITE setVolume NOTIFY volumeChanged)
    Q_PROPERTY(bool muted READ muted WRITE setMuted NOTIFY volumeChanged)
    Q_PROPERTY(double speed READ speed WRITE setSpeed NOTIFY speedChanged)
    Q_PROPERTY(QVariantList subTracks READ subTracks NOTIFY tracksChanged)
    Q_PROPERTY(QVariantList audioTracks READ audioTracks NOTIFY tracksChanged)
    Q_PROPERTY(bool subVisible READ subVisible WRITE setSubVisible NOTIFY subChanged)
    Q_PROPERTY(double subDelay READ subDelay WRITE setSubDelay NOTIFY subChanged)
    Q_PROPERTY(int subSize READ subSize WRITE setSubSize NOTIFY subChanged)
    Q_PROPERTY(int subPos READ subPos WRITE setSubPos NOTIFY subChanged)
    Q_PROPERTY(bool subBox READ subBox WRITE setSubBox NOTIFY subChanged)
    Q_PROPERTY(int aspect READ aspect WRITE setAspect NOTIFY viewChanged)
    Q_PROPERTY(double zoom READ zoom NOTIFY viewChanged)
    Q_PROPERTY(int rotation READ rotation WRITE setRotation NOTIFY viewChanged)
    Q_PROPERTY(QVariantMap av READ av NOTIFY avChanged)
    Q_PROPERTY(QStringList queue READ queue NOTIFY queueChanged)
    Q_PROPERTY(int index READ index NOTIFY queueChanged)
    Q_PROPERTY(bool hasNext READ hasNext NOTIFY queueChanged)
    Q_PROPERTY(bool hasPrev READ hasPrev NOTIFY queueChanged)
    Q_PROPERTY(int repeat READ repeat WRITE setRepeat NOTIFY queueChanged)
    Q_PROPERTY(bool shuffle READ shuffle WRITE setShuffle NOTIFY queueChanged)
    Q_PROPERTY(double loopA READ loopA NOTIFY loopChanged)
    Q_PROPERTY(double loopB READ loopB NOTIFY loopChanged)
    Q_PROPERTY(bool audioOnly READ audioOnly WRITE setAudioOnly NOTIFY stateChanged)
    Q_PROPERTY(double audioDelay READ audioDelay WRITE setAudioDelay NOTIFY subChanged)
    Q_PROPERTY(QVariantList marks READ marks NOTIFY marksChanged)
    Q_PROPERTY(QVariantList chapters READ chapters NOTIFY marksChanged)
    Q_PROPERTY(QString upNext READ upNext NOTIFY stateChanged)
    Q_PROPERTY(double sleepLeft READ sleepLeft NOTIFY sleepChanged)
    Q_PROPERTY(QSize videoSize READ videoSize NOTIFY stateChanged)

public:
    Player(Store *store, QObject *parent = nullptr);
    ~Player() override;
    mpv_handle *handle() const { return m_mpv; }
    void shutdown();
    void relabel();

    QString path() const { return m_path; }
    QString name() const;
    bool active() const { return !m_path.isEmpty(); }
    bool loading() const { return m_loading; }
    bool paused() const { return m_paused; }
    bool ended() const { return m_ended; }
    bool hasVideo() const { return m_hasVideo; }
    QString error() const { return m_error; }
    double position() const { return m_position; }
    double duration() const { return m_duration; }
    int volume() const { return m_volume; }
    bool muted() const { return m_muted; }
    double speed() const { return m_speed; }
    QVariantList subTracks() const { return m_subs; }
    QVariantList audioTracks() const { return m_audios; }
    bool subVisible() const { return m_subVisible; }
    double subDelay() const { return m_subDelay; }
    int subSize() const { return m_subSize; }
    int subPos() const { return m_subPos; }
    bool subBox() const { return m_subBox; }
    int aspect() const { return m_aspect; }
    double zoom() const { return m_zoom; }
    int rotation() const { return m_rotation; }
    QVariantMap av() const { return m_av; }
    QStringList queue() const { return m_queue; }
    int index() const { return m_index; }
    bool hasNext() const { return m_repeat == 1 ? m_queue.size() > 1 : m_index + 1 < m_queue.size(); }
    bool hasPrev() const { return m_index > 0; }
    int repeat() const { return m_repeat; }
    bool shuffle() const { return m_shuffle; }
    double loopA() const { return m_loopA; }
    double loopB() const { return m_loopB; }
    bool audioOnly() const { return m_audioOnly; }
    QSize videoSize() const { return m_sideways ? m_videoSize.transposed() : m_videoSize; }

    double audioDelay() const { return m_audioDelay; }
    QVariantList marks() const { return m_marks; }
    QVariantList chapters() const { return m_chapters; }
    QString upNext() const { return m_upNext; }
    double sleepLeft() const { return m_sleepEnd ? -1 : m_sleepAt > 0 ? std::max(0.0, (m_sleepAt - m_clock.elapsed()) / 1000.0) : 0; }

    void setAudioDelay(double d);
    void setVolume(int v);
    void setMuted(bool m);
    void setSpeed(double s);
    void setSubVisible(bool v);
    void setSubDelay(double d);
    void setSubSize(int s);
    void setSubPos(int p);
    void setSubBox(bool b);
    void setAspect(int a);
    void setRotation(int r);
    void setRepeat(int r);
    void setShuffle(bool s);
    void setAudioOnly(bool a);

    Q_INVOKABLE void play(const QStringList &queue, int index, bool fromStart = false);
    Q_INVOKABLE void enqueue(const QStringList &paths);
    Q_INVOKABLE void playAt(int index);
    void follow(const QString &from, const QString &to, bool reopen);
    Q_INVOKABLE void removeAt(int index);
    Q_INVOKABLE void next(bool byUser = true);
    Q_INVOKABLE void prev();
    Q_INVOKABLE void stop();
    Q_INVOKABLE void togglePause();
    Q_INVOKABLE void setPaused(bool p);
    Q_INVOKABLE void seek(double sec, bool exact = true);
    Q_INVOKABLE void seekBy(double sec);
    Q_INVOKABLE void step(int dir);
    Q_INVOKABLE void holdSpeed(bool on);
    Q_INVOKABLE void selectSub(int id);
    Q_INVOKABLE void selectSecondSub(int id);
    Q_INVOKABLE void selectAudio(int id);
    Q_INVOKABLE bool addSubtitle(const QString &file);
    Q_INVOKABLE void setAv(const QString &key, const QVariant &value);
    Q_INVOKABLE void resetAv();
    Q_INVOKABLE void zoomBy(double factor);
    Q_INVOKABLE void pan(double dx, double dy);
    Q_INVOKABLE void resetView();
    Q_INVOKABLE void markLoop();
    Q_INVOKABLE void setLoop(double a, double b);
    // العلامات: بترجّع true لو اتحطت، و false لو اللي في نفس المكان اتشالت
    Q_INVOKABLE bool toggleMark();
    Q_INVOKABLE void renameMark(double at, const QString &name);
    Q_INVOKABLE void removeMark(double at);
    // اللي بعده: بيتعرض كارت قبلها، ودول زرارينه
    Q_INVOKABLE void goNext();
    Q_INVOKABLE void stayHere();
    // مؤقت النوم بالدقايق. -1 مع آخر الفيديو، و 0 إلغاء
    Q_INVOKABLE void sleepIn(int minutes);
    Q_PROPERTY(bool askNext MEMBER m_askNext)
    Q_INVOKABLE QString screenshot();
    Q_INVOKABLE void setHidden(bool hidden);
    Q_INVOKABLE void useHardware(bool on);
    Q_INVOKABLE void liftSubs(bool up);

    // الصورة ما بتظهرش غير لما الشاشة تبقى جاهزة، فبنستنى قبل ما نفتح أول ملف.
    void rendererReady(bool software);

signals:
    void fileChanged();
    void stateChanged();
    void positionChanged();
    void volumeChanged();
    void speedChanged();
    void tracksChanged();
    void subChanged();
    void viewChanged();
    void avChanged();
    void queueChanged();
    void loopChanged();
    void resumed(double from);
    void autoNext(const QString &name);
    void subtitleLoaded(const QString &name);
    void subtitleFailed();
    void marksChanged();
    void sleepChanged();
    void slept();

private:
    void onEvents();
    void onProperty(mpv_event_property *p);
    void load(bool fromStart);
    void setProp(const char *name, const QVariant &v);
    void command(const QStringList &args);
    void applyAudio();
    void applyPicture();
    void applyVid();
    void readTracks(const mpv_node *n);
    void savePosition();
    void onEnded();
    void readChapters(const mpv_node *n);
    void saveMarks();
    void sleepTick();
    void sleepDone();

    mpv_handle *m_mpv = nullptr;
    Store *m_store;
    QTimer m_saveTimer, m_audioTimer;
    bool m_ready = false, m_pendingLoad = false, m_pendingFromStart = false;
    QString m_path, m_error;
    QStringList m_queue, m_order;
    int m_index = -1, m_repeat = 0;
    bool m_shuffle = false, m_sideways = false;
    bool m_loading = false, m_paused = false, m_ended = false, m_hasVideo = false, m_audioOnly = false, m_hidden = false;
    double m_position = 0, m_duration = 0, m_speed = 1, m_subDelay = 0, m_zoom = 1, m_panX = 0, m_panY = 0;
    double m_loopA = -1, m_loopB = -1, m_reopenAt = -1;
    bool m_lift = false;
    int m_volume = 100, m_subSize = 100, m_subPos = 100, m_aspect = 0, m_rotation = 0;
    bool m_muted = false, m_subVisible = true, m_subBox = false;
    QVariantList m_subs, m_audios;
    QVariantMap m_av;
    QSize m_videoSize;
    QString m_af;
    QString m_expectSub;
    double m_audioDelay = 0, m_sleepGain = 1;
    QVariantList m_marks, m_chapters;
    QString m_upNext;
    bool m_askNext = false, m_sleepEnd = false;
    qint64 m_sleepAt = 0;
    QElapsedTimer m_clock;
    QTimer m_sleepTimer;
};

class VideoItem : public QQuickFramebufferObject {
    Q_OBJECT
    Q_PROPERTY(Player *player READ player WRITE setPlayer NOTIFY playerChanged)
public:
    explicit VideoItem(QQuickItem *parent = nullptr);
    Renderer *createRenderer() const override;
    Player *player() const { return m_player; }
    void setPlayer(Player *p);
signals:
    void playerChanged();
private:
    QPointer<Player> m_player;
};

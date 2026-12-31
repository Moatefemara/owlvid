#include "player.h"
#include "lang.h"
#include "store.h"
#include <QCollator>
#include <QCoreApplication>
#include <QDateTime>
#include <QDir>
#include <QFileInfo>
#include <QOpenGLContext>
#include <QOpenGLExtraFunctions>
#include <QOpenGLFramebufferObject>
#include <QQuickOpenGLUtils>
#include <QQuickWindow>
#include <QRandomGenerator>
#include <QStandardPaths>
#include <cmath>
#include <mpv/render_gl.h>

static const int kBands[10] = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};

Player::Player(Store *store, QObject *parent) : QObject(parent), m_store(store)
{
    std::setlocale(LC_NUMERIC, "C");
    m_mpv = mpv_create();
    if (!m_mpv) qFatal("mpv");
    auto opt = [&](const char *k, const char *v) { mpv_set_option_string(m_mpv, k, v); };
    opt("config", "no");
    opt("terminal", "no");
    opt("vo", "libmpv");
    opt("idle", "yes");
    opt("keep-open", "yes");
    opt("osc", "no");
    opt("osd-level", "0");
    opt("osd-bar", "no");
    opt("input-default-bindings", "no");
    opt("input-vo-keyboard", "no");
    opt("ytdl", "no");
    opt("load-scripts", "no");
    opt("audio-client-name", "OWLVID");
    opt("audio-display", "no");
    opt("audio-fallback-to-null", "yes");
    opt("volume-max", "100");
    opt("hr-seek", "yes");
    opt("video-timing-offset", "0");
    opt("sub-auto", "fuzzy");
    opt("sub-file-paths", "subs:Subs:subtitles:Subtitles:ترجمة");
    opt("sub-codepage", "cp1256");
    opt("slang", "ar,ara,arabic");
    opt("sub-font", "IBM Plex Sans Arabic Medm");
    opt("sub-font-size", "46");
    opt("sub-border-size", "2.6");
    opt("sub-shadow-offset", "0.6");
    opt("sub-shadow-color", "#A0000000");
    opt("sub-margin-y", "34");
    opt("sub-ass-force-style", "Encoding=-1");
    opt("screenshot-format", "png");
    opt("gpu-shader-cache-dir", QDir::toNativeSeparators(QStandardPaths::writableLocation(QStandardPaths::CacheLocation) + "/gpu").toUtf8().constData());
    opt("hwdec", store->get("hardware", true).toBool() ? "auto-copy-safe" : "no");
    if (qEnvironmentVariableIsSet("OWLVID_LOG")) opt("log-file", qgetenv("OWLVID_LOG").constData());
    QByteArray fonts = QDir::toNativeSeparators(QCoreApplication::applicationDirPath() + "/fonts").toUtf8();
    mpv_set_option_string(m_mpv, "sub-fonts-dir", fonts.constData());

    m_volume = std::clamp(store->get("volume", 100).toInt(), 0, 100);
    m_muted = false;
    m_repeat = store->get("repeat", 0).toInt();
    m_shuffle = store->get("shuffle", false).toBool();
    m_subSize = std::clamp(store->get("subSize", 100).toInt(), 40, 250);
    m_subPos = std::clamp(store->get("subPos", 100).toInt(), 50, 100);
    m_subBox = store->get("subBox", false).toBool();
    m_av = store->get("av").toMap();

    if (mpv_initialize(m_mpv) < 0) qFatal("mpv init");
    mpv_request_log_messages(m_mpv, "no");
    mpv_observe_property(m_mpv, 0, "time-pos", MPV_FORMAT_DOUBLE);
    mpv_observe_property(m_mpv, 0, "duration", MPV_FORMAT_DOUBLE);
    mpv_observe_property(m_mpv, 0, "pause", MPV_FORMAT_FLAG);
    mpv_observe_property(m_mpv, 0, "eof-reached", MPV_FORMAT_FLAG);
    mpv_observe_property(m_mpv, 0, "speed", MPV_FORMAT_DOUBLE);
    mpv_observe_property(m_mpv, 0, "track-list", MPV_FORMAT_NODE);
    mpv_observe_property(m_mpv, 0, "chapter-list", MPV_FORMAT_NODE);
    mpv_observe_property(m_mpv, 0, "dwidth", MPV_FORMAT_INT64);
    mpv_observe_property(m_mpv, 0, "dheight", MPV_FORMAT_INT64);
    mpv_observe_property(m_mpv, 0, "video-params/rotate", MPV_FORMAT_INT64);
    mpv_set_wakeup_callback(m_mpv, [](void *d) {
        QMetaObject::invokeMethod(static_cast<Player *>(d), &Player::onEvents, Qt::QueuedConnection);
    }, this);

    setProp("volume", m_volume);
    setProp("sub-scale", m_subSize / 100.0);
    setProp("sub-pos", m_subPos);
    setSubBox(m_subBox);
    applyAudio();
    applyPicture();

    m_saveTimer.setInterval(5000);
    connect(&m_saveTimer, &QTimer::timeout, this, &Player::savePosition);
    m_saveTimer.start();
    m_audioTimer.setSingleShot(true);
    m_audioTimer.setInterval(90);
    connect(&m_audioTimer, &QTimer::timeout, this, &Player::applyAudio);
    m_clock.start();
    m_sleepTimer.setInterval(500);
    connect(&m_sleepTimer, &QTimer::timeout, this, &Player::sleepTick);
}

Player::~Player() { shutdown(); }

void Player::shutdown()
{
    if (!m_mpv) return;
    savePosition();
    mpv_set_wakeup_callback(m_mpv, nullptr, nullptr);
    mpv_handle *h = m_mpv;
    m_mpv = nullptr;
    mpv_terminate_destroy(h);
}

QString Player::name() const { return QFileInfo(m_path).completeBaseName(); }

void Player::setProp(const char *name, const QVariant &v)
{
    if (!m_mpv) return;
    switch (v.typeId()) {
    case QMetaType::Bool: { int f = v.toBool(); mpv_set_property_async(m_mpv, 0, name, MPV_FORMAT_FLAG, &f); break; }
    case QMetaType::Int: { int64_t i = v.toInt(); mpv_set_property_async(m_mpv, 0, name, MPV_FORMAT_INT64, &i); break; }
    case QMetaType::Double: { double d = v.toDouble(); mpv_set_property_async(m_mpv, 0, name, MPV_FORMAT_DOUBLE, &d); break; }
    default: { QByteArray s = v.toString().toUtf8(); const char *c = s.constData(); mpv_set_property_async(m_mpv, 0, name, MPV_FORMAT_STRING, &c); }
    }
}

void Player::command(const QStringList &args)
{
    if (!m_mpv) return;
    QList<QByteArray> utf;
    for (const QString &a : args) utf << a.toUtf8();
    QList<const char *> c;
    for (const QByteArray &b : utf) c << b.constData();
    c << nullptr;
    mpv_command_async(m_mpv, 0, c.data());
}

// ---------- الأحداث ----------

void Player::onEvents()
{
    while (m_mpv) {
        mpv_event *e = mpv_wait_event(m_mpv, 0);
        if (e->event_id == MPV_EVENT_NONE) break;
        switch (e->event_id) {
        case MPV_EVENT_PROPERTY_CHANGE:
            onProperty(static_cast<mpv_event_property *>(e->data));
            break;
        case MPV_EVENT_FILE_LOADED:
            m_loading = false;
            m_ended = false;
            m_error.clear();
            emit stateChanged();
            break;
        case MPV_EVENT_END_FILE: {
            auto *f = static_cast<mpv_event_end_file *>(e->data);
            if (f->reason == MPV_END_FILE_REASON_ERROR) {
                m_loading = false;
                m_hasVideo = false;
                m_error = QFileInfo::exists(m_path) ? Ar("مش قادر أشغّل الملف ده\nممكن يكون بايظ أو مش فيديو")
                                                    : Ar("الملف ده مش موجود في مكانه\nممكن يكون اتنقل أو اتمسح");
                emit stateChanged();
            }
            break;
        }
        default: break;
        }
    }
}

void Player::onProperty(mpv_event_property *p)
{
    const QByteArray n(p->name);
    auto dbl = [&](double def) { return p->format == MPV_FORMAT_DOUBLE ? *static_cast<double *>(p->data) : def; };
    auto flag = [&] { return p->format == MPV_FORMAT_FLAG && *static_cast<int *>(p->data); };
    if (n == "time-pos") {
        if (p->format != MPV_FORMAT_DOUBLE || m_loading) return;
        m_position = std::max(0.0, dbl(0));
        emit positionChanged();
    } else if (n == "duration") {
        m_duration = dbl(0);
        emit positionChanged();
    } else if (n == "pause") {
        bool v = flag();
        if (v != m_paused) { m_paused = v; emit stateChanged(); if (v) savePosition(); }
    } else if (n == "eof-reached") {
        if (flag() && !m_ended && !m_loading) onEnded();
        else if (!flag() && m_ended) { m_ended = false; emit stateChanged(); }
    } else if (n == "speed") {
        m_speed = dbl(1);
        emit speedChanged();
    } else if (n == "track-list" && p->format == MPV_FORMAT_NODE) {
        readTracks(static_cast<mpv_node *>(p->data));
    } else if (n == "chapter-list" && p->format == MPV_FORMAT_NODE) {
        readChapters(static_cast<mpv_node *>(p->data));
    } else if (n == "dwidth" && p->format == MPV_FORMAT_INT64) {
        m_videoSize.setWidth(int(*static_cast<int64_t *>(p->data)));
        emit stateChanged();
    } else if (n == "dheight" && p->format == MPV_FORMAT_INT64) {
        m_videoSize.setHeight(int(*static_cast<int64_t *>(p->data)));
        emit stateChanged();
    } else if (n == "video-params/rotate") {
        m_sideways = p->format == MPV_FORMAT_INT64 && *static_cast<int64_t *>(p->data) % 180 != 0;
        emit stateChanged();
    }
}

static QString languageName(const QString &code)
{
    static const QHash<QString, QString> names = {
        {"ar", "عربي"}, {"ara", "عربي"}, {"en", "إنجليزي"}, {"eng", "إنجليزي"}, {"fr", "فرنساوي"}, {"fre", "فرنساوي"}, {"fra", "فرنساوي"},
        {"de", "ألماني"}, {"ger", "ألماني"}, {"deu", "ألماني"}, {"es", "إسباني"}, {"spa", "إسباني"}, {"it", "إيطالي"}, {"ita", "إيطالي"},
        {"tr", "تركي"}, {"tur", "تركي"}, {"ja", "ياباني"}, {"jpn", "ياباني"}, {"ko", "كوري"}, {"kor", "كوري"}, {"zh", "صيني"}, {"chi", "صيني"}, {"zho", "صيني"},
        {"ru", "روسي"}, {"rus", "روسي"}, {"hi", "هندي"}, {"hin", "هندي"}, {"fa", "فارسي"}, {"per", "فارسي"}, {"fas", "فارسي"}, {"ur", "أردو"}, {"urd", "أردو"},
        {"pt", "برتغالي"}, {"por", "برتغالي"}, {"nl", "هولندي"}, {"dut", "هولندي"}, {"nld", "هولندي"}, {"pl", "بولندي"}, {"pol", "بولندي"},
        {"sv", "سويدي"}, {"swe", "سويدي"}, {"el", "يوناني"}, {"gre", "يوناني"}, {"ell", "يوناني"}, {"id", "إندونيسي"}, {"ind", "إندونيسي"}};
    const QString n = names.value(code.section('-', 0, 0).toLower());
    return n.isEmpty() ? n : Ar(n);
}

/** اللغة اتغيّرت: أسامي اللغات والفصول بتتكتب من جديد. */
void Player::relabel()
{
    mpv_node n;
    if (mpv_get_property(m_mpv, "track-list", MPV_FORMAT_NODE, &n) >= 0) { readTracks(&n); mpv_free_node_contents(&n); }
    if (mpv_get_property(m_mpv, "chapter-list", MPV_FORMAT_NODE, &n) >= 0) { readChapters(&n); mpv_free_node_contents(&n); }
}

void Player::readTracks(const mpv_node *n)
{
    QVariantList subs, audios;
    bool video = false;
    if (n->format == MPV_FORMAT_NODE_ARRAY)
        for (int i = 0; i < n->u.list->num; i++) {
            const mpv_node &t = n->u.list->values[i];
            if (t.format != MPV_FORMAT_NODE_MAP) continue;
            QVariantMap m;
            for (int k = 0; k < t.u.list->num; k++) {
                const mpv_node &v = t.u.list->values[k];
                QString key = QString::fromUtf8(t.u.list->keys[k]);
                if (v.format == MPV_FORMAT_STRING) m[key] = QString::fromUtf8(v.u.string);
                else if (v.format == MPV_FORMAT_FLAG) m[key] = bool(v.u.flag);
                else if (v.format == MPV_FORMAT_INT64) m[key] = int(v.u.int64);
            }
            QString type = m["type"].toString();
            if (type == "video") { video |= !m["albumart"].toBool() && !m["image"].toBool(); continue; }
            QVariantList &out = type == "sub" ? subs : audios;
            QString lang = languageName(m["lang"].toString()), title = m["title"].toString();
            QString label = m["external"].toBool() ? QFileInfo(m["external-filename"].toString()).fileName()
                                                   : (!lang.isEmpty() ? lang : (!title.isEmpty() ? title : m["lang"].toString()));
            QString extra = !m["external"].toBool() && !lang.isEmpty() ? title : QString();
            if (label.isEmpty()) label = (type == "sub" ? Ar("ترجمة ") : Ar("صوت ")) + QString::number(out.size() + 1);
            if (type == "audio" && extra.isEmpty())
                if (int ch = m["demux-channel-count"].toInt()) extra = ch == 1 ? Ar("مونو") : ch == 2 ? Ar("ستيريو") : ch == 6 ? "5.1" : ch == 8 ? "7.1" : QString::number(ch);
            out << QVariantMap{{"id", m["id"]}, {"label", label}, {"extra", extra}, {"selected", m["selected"].toBool() && m["main-selection"].toInt() == 0}, {"second", m["selected"].toBool() && m["main-selection"].toInt() == 1}, {"external", m["external"].toBool()}};
        }
    if (!m_expectSub.isEmpty() && subs.size() > m_subs.size()) {
        emit subtitleLoaded(QFileInfo(m_expectSub).fileName());
        m_expectSub.clear();
    }
    m_subs = subs;
    m_audios = audios;
    m_hasVideo = video;
    emit tracksChanged();
    emit stateChanged();
}

// ---------- الفصول والعلامات ----------

void Player::readChapters(const mpv_node *n)
{
    m_chapters.clear();
    if (n->format == MPV_FORMAT_NODE_ARRAY)
        for (int i = 0; i < n->u.list->num; i++) {
            const mpv_node &c = n->u.list->values[i];
            if (c.format != MPV_FORMAT_NODE_MAP) continue;
            double t = 0;
            QString name;
            for (int k = 0; k < c.u.list->num; k++) {
                const mpv_node &v = c.u.list->values[k];
                if (!qstrcmp(c.u.list->keys[k], "time") && v.format == MPV_FORMAT_DOUBLE) t = v.u.double_;
                if (!qstrcmp(c.u.list->keys[k], "title") && v.format == MPV_FORMAT_STRING) name = QString::fromUtf8(v.u.string);
            }
            m_chapters << QVariantMap{{"t", t}, {"n", name.isEmpty() ? Ar("فصل ") + QString::number(i + 1) : name}};
        }
    emit marksChanged();
}

void Player::saveMarks()
{
    std::sort(m_marks.begin(), m_marks.end(), [](const QVariant &a, const QVariant &b) { return a.toMap()["t"].toDouble() < b.toMap()["t"].toDouble(); });
    m_store->setMarks(m_path, m_marks);
    emit marksChanged();
}

bool Player::toggleMark()
{
    if (!active()) return false;
    for (int i = 0; i < m_marks.size(); i++)
        if (std::abs(m_marks[i].toMap()["t"].toDouble() - m_position) < 1.5) { m_marks.removeAt(i); saveMarks(); return false; }
    m_marks << QVariantMap{{"t", std::round(m_position * 1000) / 1000}, {"n", ""}};
    saveMarks();
    return true;
}

void Player::renameMark(double at, const QString &name)
{
    for (QVariant &m : m_marks) {
        QVariantMap o = m.toMap();
        if (std::abs(o["t"].toDouble() - at) < 0.01) { o["n"] = name; m = o; }
    }
    saveMarks();
}

void Player::removeMark(double at)
{
    for (int i = int(m_marks.size()) - 1; i >= 0; i--) if (std::abs(m_marks[i].toMap()["t"].toDouble() - at) < 0.01) m_marks.removeAt(i);
    saveMarks();
}

// ---------- مؤقت النوم ----------

void Player::sleepIn(int minutes)
{
    m_sleepEnd = minutes < 0;
    m_sleepAt = minutes > 0 ? m_clock.elapsed() + minutes * 60000LL : 0;
    if (m_sleepGain != 1) { m_sleepGain = 1; setProp("volume", m_volume); }
    if (m_sleepAt) m_sleepTimer.start(); else m_sleepTimer.stop();
    emit sleepChanged();
}

void Player::sleepTick()
{
    double left = sleepLeft();
    emit sleepChanged();
    if (left <= 0) { sleepDone(); return; }
    // آخر نص دقيقة الصوت بيوطى واحدة واحدة
    if (left < 30) { m_sleepGain = std::max(0.05, left / 30); setProp("volume", double(m_volume * m_sleepGain)); }
}

void Player::sleepDone()
{
    m_sleepTimer.stop();
    m_sleepAt = 0;
    m_sleepEnd = false;
    setPaused(true);
    m_sleepGain = 1;
    setProp("volume", m_volume);
    emit sleepChanged();
    emit slept();
}

// ---------- التشغيل والقايمة ----------

void Player::rendererReady(bool software)
{
    if (software) {
        // من غير كارت شاشة: تكبير الصورة الدقيق بيبقى تقيل، وأحيانًا بيطلّعها سودا، فبنستخدم الطريقة البسيطة
        for (const char *k : {"scale", "dscale", "cscale"}) setProp(k, QStringLiteral("bilinear"));
        setProp("fbo-format", QStringLiteral("rgba8"));
        setProp("dither-depth", QStringLiteral("no"));
        setProp("correct-downscaling", false);
        setProp("linear-downscaling", false);
        setProp("sigmoid-upscaling", false);
    }
    m_ready = true;
    if (m_pendingLoad) load(m_pendingFromStart);
}

void Player::play(const QStringList &queue, int index, bool fromStart)
{
    if (queue.isEmpty()) return;
    savePosition();
    m_queue = queue;
    m_index = std::clamp(index, 0, int(queue.size()) - 1);
    m_order.clear();
    if (m_shuffle) setShuffle(true);
    emit queueChanged();
    load(fromStart);
}

void Player::enqueue(const QStringList &paths)
{
    if (m_queue.isEmpty()) { play(paths, 0); return; }
    for (const QString &p : paths)
        if (!m_queue.contains(p)) m_queue << p;
    emit queueChanged();
}

void Player::load(bool fromStart)
{
    if (m_index < 0 || m_index >= m_queue.size()) return;
    m_path = m_queue[m_index];
    m_position = 0;
    m_duration = 0;
    m_error.clear();
    m_ended = false;
    m_loading = true;
    m_hasVideo = false;
    m_loopA = m_loopB = -1;
    m_subs.clear();
    m_audios.clear();
    m_expectSub.clear();
    m_upNext.clear();
    m_chapters.clear();
    m_marks = m_store->marks(m_path);
    emit marksChanged();
    emit fileChanged();
    emit stateChanged();
    emit positionChanged();
    emit loopChanged();
    emit tracksChanged();
    if (!m_ready) { m_pendingLoad = true; m_pendingFromStart = fromStart; return; }
    m_pendingLoad = false;
    double at = m_reopenAt >= 0 ? m_reopenAt : fromStart || !m_store->get("resume", true).toBool() ? 0 : m_store->position(m_path);
    setProp("start", at > 0 ? QString::number(at, 'f', 2) : QStringLiteral("none"));
    setProp("ab-loop-a", QStringLiteral("no"));
    setProp("ab-loop-b", QStringLiteral("no"));
    setProp("sub-delay", 0.0);
    m_subDelay = 0;
    setProp("audio-delay", 0.0);
    m_audioDelay = 0;
    setProp("secondary-sid", QStringLiteral("no"));
    setProp("secondary-sub-visibility", true);
    m_subVisible = true;
    setProp("sub-visibility", true);
    emit subChanged();
    resetView();
    setProp("pause", false);
    command({"loadfile", QDir::toNativeSeparators(m_path), "replace"});
    if (at > 0 && m_reopenAt < 0) emit resumed(at);
}

void Player::playAt(int i)
{
    if (i < 0 || i >= m_queue.size()) return;
    savePosition();
    m_index = i;
    emit queueChanged();
    load(false);
}

void Player::follow(const QString &from, const QString &to, bool reopen)
{
    bool any = false;
    for (QStringList *l : {&m_queue, &m_order})
        for (QString &p : *l) if (p == from) { p = to; any = true; }
    if (m_path == from) {
        if (reopen && m_error.isEmpty() && !m_ended) { // القديم هيتمسح: نكمّل من نفس المكان في الجديد
            m_reopenAt = m_position;
            const bool stopped = m_paused;
            savePosition();
            m_store->follow(from, to);
            load(false);
            m_reopenAt = -1;
            if (stopped) setPaused(true);
        } else {
            m_path = to;
            emit fileChanged();
        }
    }
    if (any) emit queueChanged();
}

void Player::removeAt(int i)
{
    if (i < 0 || i >= m_queue.size() || i == m_index) return;
    m_queue.removeAt(i);
    if (i < m_index) m_index--;
    emit queueChanged();
}

void Player::next(bool byUser)
{
    if (m_queue.isEmpty()) return;
    if (m_index + 1 < m_queue.size()) playAt(m_index + 1);
    else if (m_repeat == 1 && m_queue.size() > 1) playAt(0);
    else if (m_repeat == 1 || !byUser) seek(0);
}

void Player::prev()
{
    if (m_position > 5 || m_index <= 0) seek(0);
    else playAt(m_index - 1);
}

void Player::onEnded()
{
    if (m_repeat == 2) {
        seek(0);
        setPaused(false);
        return;
    }
    m_store->savePosition(m_path, m_duration, m_duration);
    if (m_sleepEnd) { m_ended = true; emit stateChanged(); sleepDone(); return; }
    bool more = m_index + 1 < m_queue.size();
    if (m_store->get("autoNext", true).toBool() && more) {
        m_upNext = QFileInfo(m_queue[m_index + 1]).completeBaseName();
        m_ended = true;
        if (!m_askNext) goNext();
        else emit stateChanged(); // الشاشة هتعرض كارت بالعد، وبعده goNext
        return;
    }
    if (m_repeat == 1) {
        if (m_queue.size() > 1) { m_index = 0; emit queueChanged(); load(true); }
        else { seek(0); setPaused(false); }
        return;
    }
    m_ended = true;
    emit stateChanged();
}

void Player::goNext()
{
    if (m_upNext.isEmpty() || m_index + 1 >= m_queue.size()) return;
    QString n = m_upNext;
    m_index++;
    emit queueChanged();
    load(true);
    emit autoNext(n);
}

void Player::stayHere()
{
    if (m_upNext.isEmpty()) return;
    m_upNext.clear();
    emit stateChanged();
}

void Player::stop()
{
    savePosition();
    command({"stop"});
    m_pendingLoad = false;
    m_path.clear();
    m_upNext.clear();
    m_marks.clear();
    m_chapters.clear();
    if (m_sleepAt || m_sleepEnd) sleepIn(0);
    emit marksChanged();
    m_queue.clear();
    m_order.clear();
    m_index = -1;
    m_loading = m_ended = m_hasVideo = m_audioOnly = false;
    m_error.clear();
    m_position = m_duration = 0;
    setProp("speed", 1.0);
    emit queueChanged();
    emit fileChanged();
    emit stateChanged();
    emit positionChanged();
}

void Player::savePosition()
{
    if (m_path.isEmpty() || m_loading || m_ended || m_duration <= 0 || !m_error.isEmpty()) return;
    m_store->savePosition(m_path, m_position, m_duration);
}

void Player::togglePause()
{
    if (m_ended) { seek(0); setPaused(false); return; }
    setPaused(!m_paused);
}

void Player::setPaused(bool p)
{
    setProp("pause", p);
}

void Player::seek(double sec, bool exact)
{
    if (!active()) return;
    if (m_duration > 0) sec = std::clamp(sec, 0.0, std::max(0.0, m_duration - 0.05));
    if (!m_upNext.isEmpty()) stayHere();
    command({"seek", QString::number(sec, 'f', 3), exact ? "absolute+exact" : "absolute+keyframes"});
    m_position = sec;
    emit positionChanged();
}

void Player::seekBy(double sec) { seek(m_position + sec); }

void Player::step(int dir)
{
    command({dir > 0 ? "frame-step" : "frame-back-step"});
}

void Player::setRepeat(int r)
{
    m_repeat = r % 3;
    m_store->set("repeat", m_repeat);
    emit queueChanged();
}

void Player::setShuffle(bool s)
{
    m_shuffle = s;
    m_store->set("shuffle", s);
    if (m_index >= 0 && !m_queue.isEmpty()) {
        QString now = m_queue[m_index];
        if (s) {
            m_order = m_queue;
            m_queue.removeAt(m_index);
            for (int i = m_queue.size() - 1; i > 0; i--) m_queue.swapItemsAt(i, QRandomGenerator::global()->bounded(i + 1));
            m_queue.prepend(now);
            m_index = 0;
        } else if (!m_order.isEmpty()) {
            QStringList back;
            for (const QString &p : m_order) if (m_queue.contains(p)) back << p;
            for (const QString &p : m_queue) if (!back.contains(p)) back << p;
            m_queue = back;
            m_index = m_queue.indexOf(now);
            m_order.clear();
        }
    }
    emit queueChanged();
}

// ---------- الصوت ----------

void Player::setVolume(int v)
{
    v = std::clamp(v, 0, 100);
    if (v > 0 && m_muted) setMuted(false);
    m_volume = v;
    setProp("volume", v);
    m_store->set("volume", v);
    emit volumeChanged();
}

void Player::setMuted(bool m)
{
    m_muted = m;
    setProp("mute", m);
    emit volumeChanged();
}

void Player::setSpeed(double s)
{
    setProp("speed", std::clamp(s, 0.25, 4.0));
}

void Player::holdSpeed(bool on)
{
    static double before = 1;
    if (on) { before = m_speed; setSpeed(2); }
    else setSpeed(before);
}

void Player::applyAudio()
{
    // المعادل ثم البيس ثم التوازن ثم التعلية، وفي الآخر حد أمان يمنع التشويش
    QStringList f;
    // صوت الليل: يقرّب الصوت العالي من الواطي، ويطلّع الكلام
    if (m_av["night"].toBool()) f << "bass=g=-5:f=110" << "equalizer=f=2600:t=o:w=2:g=4" << "acompressor=threshold=0.05:ratio=7:attack=12:release=350:makeup=5";
    QVariantList eq = m_av["eq"].toList();
    for (int i = 0; i < eq.size() && i < 10; i++)
        if (double g = eq[i].toDouble(); std::abs(g) > 0.05)
            f << QString("equalizer=f=%1:t=o:w=1:g=%2").arg(kBands[i]).arg(g, 0, 'f', 1);
    int bass = m_av["bass"].toInt(), bal = m_av["balance"].toInt(), boost = m_av["boost"].toInt();
    if (bass) f << QString("bass=g=%1:f=95:w=0.6").arg(bass * 0.12, 0, 'f', 1);
    if (bal) f << QString("aformat=channel_layouts=stereo,pan=stereo|c0=%1*c0|c1=%2*c1")
                      .arg(bal > 0 ? 1 - bal / 100.0 : 1.0, 0, 'f', 2).arg(bal < 0 ? 1 + bal / 100.0 : 1.0, 0, 'f', 2);
    if (boost) f << QString("volume=%1dB").arg(boost * 0.15, 0, 'f', 1);
    if (!f.isEmpty() && (boost || bass || !eq.isEmpty() || m_av["night"].toBool())) f << "alimiter=limit=0.95:level=false";
    QString af = f.isEmpty() ? QString() : "lavfi=[" + f.join(',') + "]";
    if (af == m_af) return;
    m_af = af;
    setProp("af", af);
}

void Player::applyPicture()
{
    setProp("brightness", m_av["brightness"].toInt());
    setProp("contrast", m_av["contrast"].toInt());
    setProp("saturation", m_av["saturation"].toInt());
    setProp("gamma", m_av["gamma"].toInt());
    setProp("vf", m_av["mirror"].toBool() ? QStringLiteral("hflip") : QString());
}

void Player::setAv(const QString &key, const QVariant &value)
{
    QVariant v = value;
    if (v.userType() == qMetaTypeId<QJSValue>()) v = v.value<QJSValue>().toVariant();
    m_av[key] = v;
    m_store->set("av", m_av);
    if (key == "eq" || key == "bass" || key == "balance" || key == "boost" || key == "night") { if (!m_audioTimer.isActive()) m_audioTimer.start(); }
    else applyPicture();
    emit avChanged();
}

void Player::resetAv()
{
    m_av.clear();
    m_store->set("av", m_av);
    applyAudio();
    applyPicture();
    emit avChanged();
}

// ---------- الترجمة ----------

void Player::selectSub(int id)
{
    setProp("sid", id > 0 ? QString::number(id) : QStringLiteral("no"));
    if (id > 0 && !m_subVisible) setSubVisible(true);
}

void Player::selectSecondSub(int id)
{
    setProp("secondary-sid", id > 0 ? QString::number(id) : QStringLiteral("no"));
    if (id > 0 && !m_subVisible) setSubVisible(true);
    liftSubs(m_lift);
}

void Player::setAudioDelay(double d) { m_audioDelay = std::round(std::clamp(d, -10.0, 10.0) * 10) / 10; setProp("audio-delay", m_audioDelay); emit subChanged(); }

void Player::selectAudio(int id) { setProp("aid", QString::number(id)); }

bool Player::addSubtitle(const QString &file)
{
    if (!active() || !m_mpv) return false;
    QByteArray f = QDir::toNativeSeparators(file).toUtf8();
    const char *c[] = {"sub-add", f.constData(), "select", nullptr};
    m_expectSub = file;
    if (mpv_command(m_mpv, c) < 0) {
        m_expectSub.clear();
        emit subtitleFailed();
        return false;
    }
    if (!m_subVisible) setSubVisible(true);
    return true;
}

void Player::setSubVisible(bool v) { m_subVisible = v; setProp("sub-visibility", v); setProp("secondary-sub-visibility", v); emit subChanged(); }
void Player::setSubDelay(double d) { m_subDelay = std::round(d * 10) / 10; setProp("sub-delay", m_subDelay); emit subChanged(); }

void Player::setSubSize(int s)
{
    m_subSize = std::clamp(s, 40, 250);
    setProp("sub-scale", m_subSize / 100.0);
    m_store->set("subSize", m_subSize);
    emit subChanged();
}

void Player::setSubPos(int p)
{
    m_subPos = std::clamp(p, 50, 100);
    setProp("sub-pos", m_subPos);
    m_store->set("subPos", m_subPos);
    emit subChanged();
}

// الترجمة بتطلع شوية لما الأزرار تظهر، عشان متبقاش تحتها
void Player::liftSubs(bool up)
{
    m_lift = up;
    // ومعاها الترجمة التانية بتنزل شوية من تحت اسم الفيديو. الهامش بيحرّك الاتنين، فبنعوّض اللي تحت
    char *s = m_mpv ? mpv_get_property_string(m_mpv, "secondary-sid") : nullptr;
    bool two = up && s && qstrcmp(s, "no") != 0 && qstrcmp(s, "auto") != 0;
    mpv_free(s);
    setProp("sub-margin-y", two ? 92 : 34);
    setProp("sub-pos", up ? std::min(m_subPos, two ? 94 : 86) : m_subPos);
}

void Player::setSubBox(bool b)
{
    m_subBox = b;
    setProp("sub-back-color", b ? QStringLiteral("#B0000000") : QStringLiteral("#00000000"));
    setProp("sub-border-size", b ? 0.0 : 2.6);
    setProp("sub-shadow-offset", b ? 8.0 : 0.6);
    m_store->set("subBox", b);
    emit subChanged();
}

// ---------- الصورة ----------

void Player::setAspect(int a)
{
    m_aspect = a;
    setProp("keepaspect", a != 2);
    setProp("panscan", a == 1 ? 1.0 : 0.0);
    setProp("video-aspect-override", a == 3 ? QStringLiteral("16:9") : a == 4 ? QStringLiteral("4:3") : QStringLiteral("no"));
    setProp("video-unscaled", a == 5 ? QStringLiteral("downscale-big") : QStringLiteral("no"));
    emit viewChanged();
}

void Player::setRotation(int r)
{
    m_rotation = ((r % 360) + 360) % 360;
    setProp("video-rotate", m_rotation);
    emit viewChanged();
}

void Player::zoomBy(double factor)
{
    m_zoom = std::clamp(m_zoom * factor, 1.0, 8.0);
    if (m_zoom < 1.02) { m_zoom = 1; m_panX = m_panY = 0; }
    setProp("video-zoom", std::log2(m_zoom));
    pan(0, 0);
    emit viewChanged();
}

void Player::pan(double dx, double dy)
{
    double lim = m_zoom <= 1 ? 0 : (m_zoom - 1) / m_zoom / 2;
    m_panX = std::clamp(m_panX + dx / m_zoom, -lim, lim);
    m_panY = std::clamp(m_panY + dy / m_zoom, -lim, lim);
    setProp("video-pan-x", m_panX);
    setProp("video-pan-y", m_panY);
}

void Player::resetView()
{
    m_zoom = 1;
    m_panX = m_panY = 0;
    setProp("video-zoom", 0.0);
    setProp("video-pan-x", 0.0);
    setProp("video-pan-y", 0.0);
    setAspect(0);
    setRotation(0);
}

void Player::markLoop()
{
    if (m_loopA < 0) m_loopA = m_position;
    else if (m_loopB < 0 && m_position > m_loopA + 0.3) m_loopB = m_position;
    else m_loopA = m_loopB = -1;
    setLoop(m_loopA, m_loopB);
}

void Player::setLoop(double a, double b)
{
    m_loopA = a;
    m_loopB = b;
    setProp("ab-loop-a", m_loopA < 0 ? QStringLiteral("no") : QString::number(m_loopA, 'f', 3));
    setProp("ab-loop-b", m_loopB < 0 ? QStringLiteral("no") : QString::number(m_loopB, 'f', 3));
    emit loopChanged();
}

QString Player::screenshot()
{
    if (!m_hasVideo || !m_mpv) return {};
    QString d = QStandardPaths::writableLocation(QStandardPaths::PicturesLocation) + "/OWLVID";
    QDir().mkpath(d);
    int s = int(m_position);
    QString f = QString("%1/%2 %3-%4-%5.png").arg(d, name().left(80)).arg(s / 3600, 2, 10, QChar('0')).arg(s / 60 % 60, 2, 10, QChar('0')).arg(s % 60, 2, 10, QChar('0'));
    for (int i = 2; QFileInfo::exists(f); i++) f = f.left(f.lastIndexOf(i == 2 ? ".png" : " (")) + QString(" (%1).png").arg(i);
    QByteArray b = QDir::toNativeSeparators(f).toUtf8();
    const char *c[] = {"screenshot-to-file", b.constData(), "video", nullptr};
    return mpv_command(m_mpv, c) < 0 ? QString() : f;
}

void Player::applyVid() { setProp("vid", m_audioOnly || m_hidden ? QStringLiteral("no") : QStringLiteral("auto")); }

void Player::setAudioOnly(bool a)
{
    if (m_audioOnly == a) return;
    m_audioOnly = a;
    applyVid();
    emit stateChanged();
}

// لما الشاشة تستخبى بنوقف فك الصورة ونسيب الصوت بس، عشان الجهاز يرتاح.
void Player::setHidden(bool hidden)
{
    if (m_hidden == hidden) return;
    m_hidden = hidden;
    if (active()) applyVid();
}

void Player::useHardware(bool on)
{
    m_store->set("hardware", on);
    setProp("hwdec", on ? QStringLiteral("auto-copy-safe") : QStringLiteral("no"));
}

// ---------- رسم الصورة ----------

class VideoRenderer : public QQuickFramebufferObject::Renderer {
public:
    explicit VideoRenderer(Player *p, const VideoItem *item) : m_player(p), m_item(const_cast<VideoItem *>(item)) {}
    ~VideoRenderer() override
    {
        if (m_ctx) mpv_render_context_free(m_ctx);
    }
    QOpenGLFramebufferObject *createFramebufferObject(const QSize &size) override
    {
        if (!m_ctx && m_player && m_player->handle()) {
            mpv_opengl_init_params gl{[](void *, const char *name) -> void * {
                                          QOpenGLContext *c = QOpenGLContext::currentContext();
                                          return c ? reinterpret_cast<void *>(c->getProcAddress(name)) : nullptr;
                                      }, nullptr};
            mpv_render_param params[]{{MPV_RENDER_PARAM_API_TYPE, const_cast<char *>(MPV_RENDER_API_TYPE_OPENGL)},
                                      {MPV_RENDER_PARAM_OPENGL_INIT_PARAMS, &gl},
                                      {MPV_RENDER_PARAM_INVALID, nullptr}};
            if (mpv_render_context_create(&m_ctx, m_player->handle(), params) >= 0) {
                mpv_render_context_set_update_callback(m_ctx, [](void *d) {
                    auto *item = static_cast<VideoItem *>(d);
                    QMetaObject::invokeMethod(item, &QQuickItem::update, Qt::QueuedConnection);
                }, m_item);
                const QByteArray gpu = reinterpret_cast<const char *>(QOpenGLContext::currentContext()->functions()->glGetString(GL_RENDERER));
                bool software = gpu.contains("llvmpipe") || gpu.contains("softpipe") || gpu.contains("SwiftShader") || gpu.contains("GDI Generic");
                Player *p = m_player;
                QMetaObject::invokeMethod(p, [p, software] { p->rendererReady(software); }, Qt::QueuedConnection);
            } else {
                qWarning("OWLVID: mpv render context failed");
            }
        }
        return QQuickFramebufferObject::Renderer::createFramebufferObject(size);
    }
    // Qt وmpv بيرسموا في نفس المكان، فبنرجّع إعدادات الرسم لأصلها قبل كل واحد فيهم
    static void cleanState()
    {
        QQuickOpenGLUtils::resetOpenGLState();
        QOpenGLExtraFunctions *f = QOpenGLContext::currentContext()->extraFunctions();
        f->glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        for (GLenum e : {0x0CF2 /*ROW_LENGTH*/, 0x0CF3 /*SKIP_ROWS*/, 0x0CF4 /*SKIP_PIXELS*/}) f->glPixelStorei(e, 0);
        f->glBindBuffer(0x88EC /*PIXEL_UNPACK_BUFFER*/, 0);
        f->glDisable(GL_CULL_FACE);
        for (int i = 7; i >= 0; i--) {
            f->glActiveTexture(GL_TEXTURE0 + GLenum(i));
            f->glBindSampler(GLuint(i), 0);
        }
    }
    void render() override
    {
        if (!m_ctx) return;
        cleanState();
        QOpenGLFramebufferObject *fbo = framebufferObject();
        mpv_opengl_fbo target{int(fbo->handle()), fbo->width(), fbo->height(), 0};
        int flip = 0, block = 0;
        mpv_render_param params[]{{MPV_RENDER_PARAM_OPENGL_FBO, &target},
                                  {MPV_RENDER_PARAM_FLIP_Y, &flip},
                                  {MPV_RENDER_PARAM_BLOCK_FOR_TARGET_TIME, &block},
                                  {MPV_RENDER_PARAM_INVALID, nullptr}};
        mpv_render_context_render(m_ctx, params);
        cleanState();
    }

private:
    QPointer<Player> m_player;
    VideoItem *m_item;
    mpv_render_context *m_ctx = nullptr;
};

VideoItem::VideoItem(QQuickItem *parent) : QQuickFramebufferObject(parent) {}

void VideoItem::setPlayer(Player *p)
{
    m_player = p;
    emit playerChanged();
    update();
}

QQuickFramebufferObject::Renderer *VideoItem::createRenderer() const { return new VideoRenderer(m_player, this); }

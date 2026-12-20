package com.libra.mixer;

import java.util.ArrayList;
import java.util.List;

/**
 * Deshacer/rehacer por instantáneas. Cada estado guarda una copia ligera de
 * las pistas (el PCM y las miniaturas se comparten, no se duplican) y de los
 * textos; también la pista seleccionada y la posición del cursor.
 */
public final class History {

    public static final class State {
        final ArrayList<Track> tracks = new ArrayList<Track>();
        final ArrayList<TextItem> texts = new ArrayList<TextItem>();
        int selected = -1;
        double playhead = 0;
        String sig = "";
    }

    private static final int MAX = 60;

    private final ArrayList<State> states = new ArrayList<State>();
    private int index = -1;

    /** Borra el historial y fija el estado actual como base. */
    public void reset(List<Track> tracks, List<TextItem> texts,
                      int selected, double playhead) {
        states.clear();
        index = -1;
        commit(tracks, texts, selected, playhead);
    }

    /** Añade el estado actual si ha cambiado respecto al último. */
    public void commit(List<Track> tracks, List<TextItem> texts,
                       int selected, double playhead) {
        State s = new State();
        for (int i = 0; i < tracks.size(); i++) s.tracks.add(tracks.get(i).snapshot());
        for (int i = 0; i < texts.size(); i++) s.texts.add(texts.get(i).copy());
        s.selected = selected;
        s.playhead = playhead;
        s.sig = signature(s);

        if (index >= 0 && index < states.size() && s.sig.equals(states.get(index).sig)) {
            states.get(index).selected = selected;
            states.get(index).playhead = playhead;
            return;
        }
        while (states.size() > index + 1) states.remove(states.size() - 1);
        states.add(s);
        if (states.size() > MAX) states.remove(0);
        index = states.size() - 1;
    }

    public int size() { return states.size(); }

    public boolean canUndo() { return index > 0; }

    public boolean canRedo() { return index >= 0 && index < states.size() - 1; }

    public State undo() {
        if (!canUndo()) return null;
        index--;
        return states.get(index);
    }

    public State redo() {
        if (!canRedo()) return null;
        index++;
        return states.get(index);
    }

    private static String signature(State s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.tracks.size(); i++) {
            Track t = s.tracks.get(i);
            b.append(t.name).append('|').append(t.start).append('|')
                    .append(t.trimStart).append('|').append(t.trimEnd).append('|')
                    .append(t.gain).append('|').append(t.mute).append('|')
                    .append(t.solo).append('|').append(t.lock).append('|')
                    .append(t.loop).append('|').append(t.loopCount).append('|')
                    .append(t.fadeIn).append('|').append(t.fadeOut).append('|')
                    .append(t.enterFx).append('|').append(t.exitFx).append('|')
                    .append(t.imgX).append('|').append(t.imgY).append('|')
                    .append(t.imgScale).append('|').append(t.imgAlpha).append('|')
                    .append(t.imgShape).append('|').append(t.imgBorder).append('|')
                    .append(t.imgBorderColor).append('|').append(t.imgShadow).append('|')
                    .append(t.img3d).append('|')
                    .append(t.color).append('|').append(t.videoUri).append('|')
                    .append(t.imageUri).append(';');
        }
        b.append('#');
        for (int i = 0; i < s.texts.size(); i++) {
            TextItem x = s.texts.get(i);
            b.append(x.text).append('|').append(x.start).append('|').append(x.end)
                    .append('|').append(x.pos).append('|').append(x.x)
                    .append('|').append(x.y).append('|').append(x.effect)
                    .append('|').append(x.font).append('|').append(x.textFx)
                    .append('|').append(x.align).append('|').append(x.letterSpacing)
                    .append('|').append(x.upper).append('|').append(x.boxStyle)
                    .append('|').append(x.opacity).append('|')
                    .append(x.color).append('|').append(x.sizePct).append(';');
        }
        return b.toString();
    }
}

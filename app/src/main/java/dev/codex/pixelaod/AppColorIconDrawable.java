package dev.codex.pixelaod;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

/**
 * An app launcher icon chosen by "Colored Notification Icons". The type tells the clock host to
 * show it untouched: a black-and-white launcher icon is otherwise indistinguishable from a template
 * glyph and would be flattened to white. The mark survives the notification icon snapshot cache.
 */
final class AppColorIconDrawable extends BitmapDrawable {
    private final State state;

    AppColorIconDrawable(Resources resources, Bitmap bitmap) {
        this(resources, new State(bitmap));
    }

    private AppColorIconDrawable(Resources resources, State state) {
        super(resources, state.bitmap);
        this.state = state;
    }

    /** Cacheable state that recreates this type; the platform's own state would lose it. */
    Drawable.ConstantState snapshotState() {
        return state;
    }

    private static final class State extends Drawable.ConstantState {
        private final Bitmap bitmap;

        State(Bitmap bitmap) {
            this.bitmap = bitmap;
        }

        @Override
        public Drawable newDrawable() {
            return newDrawable(null);
        }

        @Override
        public Drawable newDrawable(Resources resources) {
            return new AppColorIconDrawable(resources, this);
        }

        @Override
        public int getChangingConfigurations() {
            return 0;
        }
    }
}

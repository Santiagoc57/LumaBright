package com.lumacontrol.filtro;

import static org.junit.Assert.*;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

/** Opening the app must not load the 500 MB model: the phrases it always asks for come from disk. */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 34, application = android.app.Application.class)
public class PhrasesTest {
    @Test public void savedPhraseComesBackWithoutTheModel() {
        Context c = RuntimeEnvironment.getApplication(); float[] v = new float[Meaning.DIM]; for (int i = 0; i < v.length; i++) v[i] = i / 7f;
        Meaning.dropPhrases(); Meaning.keepPhrase(c, "una foto cualquiera", v); Meaning.keepPhrase(c, "un meme", new float[Meaning.DIM]);
        Meaning.dropPhrases(); assertArrayEquals(v, Meaning.phrase(c, "una foto cualquiera"), 0f);
    }
}

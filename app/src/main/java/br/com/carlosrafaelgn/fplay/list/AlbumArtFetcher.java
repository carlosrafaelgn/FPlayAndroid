//
// FPlayAndroid is distributed under the FreeBSD License
//
// Copyright (c) 2013-2014, Carlos Rafael Gimenes das Neves
// All rights reserved.
//
// Redistribution and use in source and binary forms, with or without
// modification, are permitted provided that the following conditions are met:
//
// 1. Redistributions of source code must retain the above copyright notice, this
//    list of conditions and the following disclaimer.
// 2. Redistributions in binary form must reproduce the above copyright notice,
//    this list of conditions and the following disclaimer in the documentation
//    and/or other materials provided with the distribution.
//
// THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
// ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
// WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
// DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
// ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
// (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
// LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
// ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
// (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
// SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
//
// The views and conclusions contained in the software and documentation are those
// of the authors and should not be interpreted as representing official policies,
// either expressed or implied, of the FreeBSD Project.
//
// https://github.com/carlosrafaelgn/FPlayAndroid
//
package br.com.carlosrafaelgn.fplay.list;

import android.content.ContentResolver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;

import java.io.InputStream;

import br.com.carlosrafaelgn.fplay.playback.Player;
import br.com.carlosrafaelgn.fplay.plugin.SongInfo;
import br.com.carlosrafaelgn.fplay.ui.UI;
import br.com.carlosrafaelgn.fplay.util.BitmapLruCache;
import br.com.carlosrafaelgn.fplay.util.DelaunayArtGenerator;
import br.com.carlosrafaelgn.fplay.util.ReleasableBitmapWrapper;

//Good information:
//http://developer.android.com/training/displaying-bitmaps/manage-memory.html
//http://developer.android.com/training/displaying-bitmaps/cache-bitmap.html
//http://developer.android.com/reference/android/util/LruCache.html
public final class AlbumArtFetcher implements Runnable, Handler.Callback {
	public interface AlbumArtFetcherListener {
		//Runs on a SECONDARY thread
		//When the actual album art is missing and UI.proceduralMissingAlbumArt is true, bitmap
		//is a procedurally generated image, and bitmap.albumId.type is TYPE_PROCEDURAL
		void albumArtFetched(ReleasableBitmapWrapper bitmap, int requestId);

		//Runs on a SECONDARY thread
		//null means the album id is unknown (fileUriForRequestId() and artistIdForRequestId() will be used)
		//TYPE_ALBUM_ID keys fetch the actual album art, TYPE_PROCEDURAL keys generate an image using key.key as seed
		BitmapLruCache.Key albumIdForRequestId(int requestId);

		//Runs on a SECONDARY thread
		String fileUriForRequestId(int requestId);

		//Runs on a SECONDARY thread
		long artistIdForRequestId(int requestId);

		//Runs on a SECONDARY thread
		//Only called when the actual album art is missing, albumIdForRequestId() did not return a
		//TYPE_PROCEDURAL key and UI.proceduralMissingAlbumArt is true
		//Must return 0 if no procedurally generated image should be used (see getProceduralSeed())
		long proceduralSeedForRequestId(int requestId);
	}

	public static final int DEFAULT_MAX_SIZE = 8 * 1024 * 1024;
	//Used only by the file browser (FileSt.albumId) to indicate the album has no actual album art
	public static final Long ZERO_ALBUM_ID = 0L;

	private final Object sync;
	private final BitmapFactory.Options opts;
	private final ContentResolver contentResolver;
	private final String audioDataSelection;
	private final String[] artistAlbumArtProjection, audioAlbumIdProjection, tempSelection;
	private final Uri audioExternalUri;
	private volatile BitmapLruCache cache;
	//incremented by purge(), so that bitmaps created before a purge (possibly using outdated
	//settings) are not added to the cache after it
	private volatile int cacheGeneration;
	private byte[] tempStorage;
	private Canvas canvas;
	private Paint paint;
	private final Rect srcR, dstR;
	private Handler handler;
	private Looper looper;
	private int nextRequestId;

	/**
	 * Setup LRU cache, canvas for bitmap
	 * set maximum memory limit for cache to maxSize (in bytes)
	 * and maximum number of cached items to maxItems (0 = no limit)
	 * and start a new thread to fetch bitmap.
	 */
	public AlbumArtFetcher(int maxSize, int maxItems) {
		sync = new Object();
		opts = new BitmapFactory.Options();
		contentResolver = Player.theApplication.getContentResolver();
		audioDataSelection = "_data=?"; //MediaStore.Audio.AudioColumns.DATA + "=?";
		//albumIdSelection = MediaStore.Audio.Albums._ID + "=?";
		//albumArtProjection = new String[] { MediaStore.Audio.Albums.ALBUM_ART };
		//ALBUM_ID can only be used when not accessing albums directly, because when we are
		//accessing albums, either general albums or the albums of a specific artist, _ID
		//MUST be used!!!
		//ALBUM_ART (or "album_art") column always returns null on API 29+
		artistAlbumArtProjection = new String[] { (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ? "album_id" : "_id" }; //MediaStore.Audio.Albums._ID, MediaStore.Audio.Albums.ALBUM_ART };
		audioAlbumIdProjection = new String[] { "album_id" }; //MediaStore.Audio.Albums.ALBUM_ID };
		tempSelection = new String[1];
		audioExternalUri = Uri.parse("content://media/external/audio/media"); //MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
		long max = Runtime.getRuntime().maxMemory();
		max >>= 4; //1/16
		//do not eat up more than maxSize bytes
		if (max > (long)maxSize)
			max = maxSize;
		cache = new BitmapLruCache((int)max, maxItems);
		tempStorage = new byte[16384];
		canvas = new Canvas();
		paint = new Paint();
		paint.setAntiAlias(true);
		paint.setFilterBitmap(true);
		paint.setDither(false);
		srcR = new Rect();
		dstR = new Rect();
		final Thread thread = new Thread(this, "Album Art Fetcher Thread");
		thread.setDaemon(true);
		thread.start();
		synchronized (sync) {
			if (handler == null) {
				try {
					sync.wait();
				} catch (Throwable ex) {
					//just ignore...
				}
			}
		}
	}
	
	//Runs on a SECONDARY thread
	@Override
	public void run() {
		Looper.prepare();
		looper = Looper.myLooper();
		//noinspection ConstantConditions
		synchronized (sync) {
			handler = new Handler(looper, this);
			sync.notify();
		}
		Looper.loop();
	}
	
	//Runs on a SECONDARY thread

	/**
	 * Get the URI for a file's album art and fetch it into
	 * a bitmap, add item to cache.
	 * @param msg AlbumArtFetcherListener as a Message object
	 */
	@Override
	public boolean handleMessage(Message msg) {
		final AlbumArtFetcherListener listener = (AlbumArtFetcherListener)msg.obj;
		final Canvas canvas = this.canvas;
		final Paint paint = this.paint;
		//must be read before reading any settings (such as UI.proceduralAlbumArt)
		final int generation = cacheGeneration;
		msg.obj = null;
		String fileUri = null;
		BitmapLruCache.Key key;
		Long albumId = null;
		long artistId = 0;
		Bitmap bitmap = null, bitmap2 = null;
		ReleasableBitmapWrapper w;
		InputStream inputStream = null;

		if (listener == null)
			return true;

		if (canvas == null || paint == null) {
			listener.albumArtFetched(null, msg.what);
			return true;
		}

		if ((key = listener.albumIdForRequestId(msg.what)) == null &&
			(fileUri = listener.fileUriForRequestId(msg.what)) == null &&
			(artistId = listener.artistIdForRequestId(msg.what)) == 0) {
			albumArtMissing(listener, msg.what, msg.arg1, 0);
			return true;
		}

		if (key != null) {
			if (key.type == BitmapLruCache.Key.TYPE_PROCEDURAL) {
				//the actual album art is already known to be missing
				albumArtMissing(listener, msg.what, msg.arg1, key.key);
				return true;
			}
			albumId = key.key;
		}

		try {
			if (fileUri != null) {
				tempSelection[0] = fileUri;
				final Cursor cursor = contentResolver.query(audioExternalUri, audioAlbumIdProjection, audioDataSelection, tempSelection, null);
				if (cursor != null) {
					if (cursor.moveToNext()) {
						albumId = cursor.getLong(0);
						key = albumIdKey(albumId);
					}
					cursor.close();
				}
			}
			if (albumId != null) {
				if (opts.mCancel)
					return true;

				synchronized (sync) {
					if (cache != null && (w = cache.get(key)) != null) {
						listener.albumArtFetched(w, msg.what);
						return true;
					}
				}
			}
			if (albumId == null && artistId != 0 && contentResolver != null) {
				//try to fetch the first album for this artist
				//final Cursor cursor = contentResolver.query(MediaStore.Audio.Artists.Albums.getContentUri("external", artistId), artistAlbumArtProjection, null, null, null);
				final Cursor cursor = contentResolver.query(Uri.parse("content://media/external/audio/artists/" + artistId + "/albums"), artistAlbumArtProjection, null, null, null);
				if (cursor != null) {
					while (!opts.mCancel && cursor.moveToNext()) {
						try {
							albumId = cursor.getLong(0);
							key = albumIdKey(albumId);
							break;
						} catch (Throwable ex) {
							//try next album
						}
					}
					cursor.close();
				}

				if (albumId == null) {
					albumArtMissing(listener, msg.what, msg.arg1, 0);
					return true;
				}

				synchronized (sync) {
					if (cache != null && (w = cache.get(key)) != null) {
						listener.albumArtFetched(w, msg.what);
						return true;
					}
				}
			}

			if (albumId == null || contentResolver == null) {
				albumArtMissing(listener, msg.what, msg.arg1, 0);
				return true;
			}

			if (opts.mCancel)
				return true;

			if (UI.proceduralAlbumArt) {
				bitmap = DelaunayArtGenerator.generate(albumId, msg.arg1 <= 0 ? 768 : msg.arg1, canvas, paint);
				w = new ReleasableBitmapWrapper(bitmap, key);
			} else {
				opts.inJustDecodeBounds = true;
				opts.inTempStorage = tempStorage;

				final Uri albumArtUri = Uri.parse("content://media/external/audio/albumart/" + albumId);

				inputStream = contentResolver.openInputStream(albumArtUri);
				if (inputStream == null) {
					albumArtMissing(listener, msg.what, msg.arg1, 0);
					return true;
				}
				BitmapFactory.decodeStream(inputStream, null, opts);
				try {
					inputStream.close();
				} catch (Throwable ex) {
					//just ignore...
				}
				inputStream = null;

				int ss = 0;
				if (msg.arg1 > 0) {
					int s = Math.max(opts.outWidth, opts.outHeight);
					do {
						ss++;
						s >>= 1;
					} while (s > msg.arg1);
				} else {
					ss = 1;
				}

				//opts.inInputShareable = false;
				opts.inPreferQualityOverSpeed = false;
				opts.inJustDecodeBounds = false;
				opts.inScaled = false;
				opts.inDensity = 0;
				opts.inTargetDensity = 0;
				opts.inPreferredConfig = Bitmap.Config.RGB_565;
				opts.inSampleSize = 1 << (ss - 1);
				if (opts.mCancel)
					return true;

				inputStream = contentResolver.openInputStream(albumArtUri);
				if (inputStream == null) {
					albumArtMissing(listener, msg.what, msg.arg1, 0);
					return true;
				}
				bitmap = BitmapFactory.decodeStream(inputStream, null, opts);
				if (bitmap == null) {
					albumArtMissing(listener, msg.what, msg.arg1, 0);
					return true;
				}
				try {
					inputStream.close();
				} catch (Throwable ex) {
					//just ignore...
				}
				inputStream = null;

				//I decided to do all this work here, because Bitmap.createScaledBitmap()
				//creates a lot of temporary objects every time it is called, including
				//a Canvas and a Paint
				if (msg.arg1 <= 0 || (opts.outWidth == msg.arg1 && opts.outHeight == msg.arg1)) {
					w = new ReleasableBitmapWrapper(bitmap, key);
				} else {
					srcR.right = opts.outWidth;
					srcR.bottom = opts.outHeight;
					if (srcR.right >= srcR.bottom) {
						dstR.right = msg.arg1;
						dstR.bottom = (srcR.bottom * msg.arg1) / srcR.right;
						//if we are missing the size by a handful of pixels, let's just
						//stretch the image a little bit... ;)
						if ((msg.arg1 - dstR.bottom) <= UI._4dp)
							dstR.bottom = msg.arg1;
					} else {
						dstR.bottom = msg.arg1;
						dstR.right = (srcR.right * msg.arg1) / srcR.bottom;
						//if we are missing the size by a handful of pixels, let's just
						//stretch the image a little bit... ;)
						if ((msg.arg1 - dstR.right) <= UI._4dp)
							dstR.right = msg.arg1;
					}
					bitmap2 = Bitmap.createBitmap(dstR.right, dstR.bottom, Bitmap.Config.RGB_565);
					canvas.setBitmap(bitmap2);
					canvas.drawBitmap(bitmap, srcR, dstR, paint);
					bitmap.recycle();
					w = new ReleasableBitmapWrapper(bitmap2, key);
				}
			}

			//from now on, w owns the bitmap (and the catch block below must not recycle it)
			bitmap = null;
			bitmap2 = null;
			cacheAndDeliver(key, w, generation, listener, msg.what);
		} catch (Throwable ex) {
			try {
				if (bitmap != null)
					bitmap.recycle();
			} catch (Throwable ex2) {
				ex2.printStackTrace();
			}
			try {
				if (bitmap2 != null)
					bitmap2.recycle();
			} catch (Throwable ex2) {
				ex2.printStackTrace();
			}
			try {
				if (inputStream != null)
					inputStream.close();
			} catch (Throwable ex2) {
				ex2.printStackTrace();
			}
			albumArtMissing(listener, msg.what, msg.arg1, 0);
			ex.printStackTrace();
			return true;
		}

		return true;

		/* I know Git is here... But, I'll keep these lines here for historical purposes... :)
		final AlbumArtFetcherListener listener = (AlbumArtFetcherListener)msg.obj;
		final Canvas canvas = this.canvas;
		final Paint paint = this.paint;
		msg.obj = null;
		String albumArtUri, fileUri = null;
		Long albumId;
		long artistId = 0;
		Bitmap bitmap = null, bitmap2 = null;
		ReleasableBitmapWrapper w;

		if (listener == null)
			return true;

		if (canvas == null || paint == null) {
			listener.albumArtFetched(null, msg.what);
			return true;
		}

		albumArtUri = listener.albumArtUriForRequestId(msg.what);
		if ((albumId = listener.albumIdForRequestId(msg.what)) == null &&
			(fileUri = listener.fileUriForRequestId(msg.what)) == null &&
			(artistId = listener.artistIdForRequestId(msg.what)) == 0) {
			listener.albumArtFetched(null, msg.what);
			return true;
		}

		try {
			if (fileUri != null) {
				tempSelection[0] = fileUri;
				final Cursor cursor = contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, audioAlbumIdProjection, audioDataSelection, tempSelection, null);
				if (cursor != null) {
					if (cursor.moveToNext())
						albumId = cursor.getLong(0);
					cursor.close();
				}
			}
			if (albumId != null) {
				if (opts.mCancel)
					return true;

				synchronized (sync) {
					if (cache != null && (w = cache.get(albumId)) != null) {
						listener.albumArtFetched(w, msg.what);
						return true;
					}
				}

				if (albumArtUri == null) {
					tempSelection[0] = Long.toString(albumId);
					final Cursor cursor = contentResolver.query(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumArtProjection, albumIdSelection, tempSelection, null);
					if (cursor != null) {
						if (cursor.moveToNext())
							albumArtUri = cursor.getString(0);
						cursor.close();

						if (opts.mCancel)
							return true;
					}
				}
			}
			if ((albumId == null || albumArtUri == null) && artistId != 0 && contentResolver != null) {
				//try to fetch the first album for this artist
				final Cursor cursor = contentResolver.query(MediaStore.Audio.Artists.Albums.getContentUri("external", artistId), artistAlbumArtProjection, null, null, null);
				if (cursor != null) {
					while (albumArtUri == null && !opts.mCancel && cursor.moveToNext()) {
						albumId = cursor.getLong(0);
						albumArtUri = cursor.getString(1);
					}
					cursor.close();
				}
				if (albumId == null || albumArtUri == null) {
					listener.albumArtFetched(null, msg.what);
					return true;
				}
				synchronized (sync) {
					if (cache != null && (w = cache.get(albumId)) != null) {
						listener.albumArtFetched(w, msg.what);
						return true;
					}
				}
			}

			if (albumId == null || albumArtUri == null) {
				listener.albumArtFetched(null, msg.what);
				return true;
			}

			if (opts.mCancel)
				return true;

			opts.inJustDecodeBounds = true;
			opts.inTempStorage = tempStorage;
			BitmapFactory.decodeFile(albumArtUri, opts);
			int ss = 0;
			if (msg.arg1 > 0) {
				int s = ((opts.outWidth >= opts.outHeight) ? opts.outWidth : opts.outHeight);
				do {
					ss++;
					s >>= 1;
				} while (s > msg.arg1);
			} else {
				ss = 1;
			}
			//opts.inInputShareable = false;
			opts.inPreferQualityOverSpeed = false;
			opts.inJustDecodeBounds = false;
			opts.inScaled = false;
			opts.inDensity = 0;
			opts.inTargetDensity = 0;
			opts.inPreferredConfig = Bitmap.Config.RGB_565;
			opts.inSampleSize = 1 << (ss - 1);
			if (opts.mCancel)
				return true;
			bitmap = BitmapFactory.decodeFile(albumArtUri, opts);
			//I decided to do all this work here, because Bitmap.createScaledBitmap()
			//creates a lot of temporary objects every time it is called, including
			//a Canvas and a Paint
			if (msg.arg1 <= 0 || (opts.outWidth == msg.arg1 && opts.outHeight == msg.arg1)) {
				w = new ReleasableBitmapWrapper(bitmap, albumId, albumArtUri);
			} else {
				srcR.right = opts.outWidth;
				srcR.bottom = opts.outHeight;
				if (srcR.right >= srcR.bottom) {
					dstR.right = msg.arg1;
					dstR.bottom = (srcR.bottom * msg.arg1) / srcR.right;
					//if we are missing the size by a handful of pixels, let's just
					//stretch the image a little bit... ;)
					if ((msg.arg1 - dstR.bottom) <= UI._4dp)
						dstR.bottom = msg.arg1;
				} else {
					dstR.bottom = msg.arg1;
					dstR.right = (srcR.right * msg.arg1) / srcR.bottom;
					//if we are missing the size by a handful of pixels, let's just
					//stretch the image a little bit... ;)
					if ((msg.arg1 - dstR.right) <= UI._4dp)
						dstR.right = msg.arg1;
				}
				bitmap2 = Bitmap.createBitmap(dstR.right, dstR.bottom, Bitmap.Config.RGB_565);
				canvas.setBitmap(bitmap2);
				canvas.drawBitmap(bitmap, srcR, dstR, paint);
				bitmap.recycle();
				w = new ReleasableBitmapWrapper(bitmap2, albumId, albumArtUri);
			}

			synchronized (sync) {
				if (cache != null) {
					cache.put(albumId, w);
					listener.albumArtFetched(w, msg.what);
				}
			}
		} catch (Throwable ex) {
			try {
				if (bitmap != null)
					bitmap.recycle();
			} catch (Throwable ex2) {
				ex2.printStackTrace();
			}
			try {
				if (bitmap2 != null)
					bitmap2.recycle();
			} catch (Throwable ex2) {
				ex2.printStackTrace();
			}
			listener.albumArtFetched(null, msg.what);
			ex.printStackTrace();
			return true;
		}

		return true;
		*/
	}

	//Runs on a SECONDARY thread
	//Called when the actual album art is missing: replaces it with a procedurally generated
	//image if UI.proceduralMissingAlbumArt is true, or notifies the listener with null otherwise
	//seed can be 0, in which case the listener is asked for the seed
	private void albumArtMissing(AlbumArtFetcherListener listener, int requestId, int desiredSize, long seed) {
		if (opts.mCancel)
			return;

		//must be read before reading UI.proceduralMissingAlbumArt
		final int generation = cacheGeneration;
		final Canvas canvas = this.canvas;
		final Paint paint = this.paint;
		if (!UI.proceduralMissingAlbumArt || canvas == null || paint == null ||
			(seed == 0 && (seed = listener.proceduralSeedForRequestId(requestId)) == 0)) {
			listener.albumArtFetched(null, requestId);
			return;
		}

		Bitmap bitmap = null;
		try {
			final BitmapLruCache.Key key = proceduralKey(seed);
			ReleasableBitmapWrapper w;
			synchronized (sync) {
				if (cache == null)
					return;
				if ((w = cache.get(key)) != null) {
					listener.albumArtFetched(w, requestId);
					return;
				}
			}
			bitmap = DelaunayArtGenerator.generate(seed, (desiredSize <= 0) ? 768 : desiredSize, canvas, paint);
			//the TYPE_PROCEDURAL key tells the listener the actual album art is missing
			w = new ReleasableBitmapWrapper(bitmap, key);
			bitmap = null;
			cacheAndDeliver(key, w, generation, listener, requestId);
		} catch (Throwable ex) {
			try {
				if (bitmap != null)
					bitmap.recycle();
			} catch (Throwable ex2) {
				ex2.printStackTrace();
			}
			listener.albumArtFetched(null, requestId);
			ex.printStackTrace();
		}
	}

	//Runs on a SECONDARY thread
	//Adds w to the cache and delivers it to the listener, unless the cache has been purged since
	//generation was read: in that case, w is still delivered, but it is not added to the cache, so
	//that no later request will ever receive a bitmap created using outdated settings
	private void cacheAndDeliver(BitmapLruCache.Key key, ReleasableBitmapWrapper w, int generation, AlbumArtFetcherListener listener, int requestId) {
		final boolean deliver;
		synchronized (sync) {
			if (cache == null) {
				//the fetcher has been stopped
				deliver = false;
			} else if (generation == cacheGeneration) {
				//the cache takes ownership of w's initial reference
				cache.put(key, w);
				listener.albumArtFetched(w, requestId);
				return;
			} else {
				deliver = true;
			}
		}
		//listeners call addRef() inside albumArtFetched() if they keep the bitmap, so it is
		//safe to release our reference afterwards
		if (deliver)
			listener.albumArtFetched(w, requestId);
		w.release();
	}

	//Runs on the MAIN thread
	//key == null means the album id is unknown, and a TYPE_PROCEDURAL key means the actual album
	//art is known to be missing (in which case the procedurally generated image, if any, is returned)
	public ReleasableBitmapWrapper getAlbumArt(BitmapLruCache.Key key, int desiredSize, int requestId, AlbumArtFetcherListener listener) {
		synchronized (sync) {
			if (cache == null)
				return null;
			if (key != null && (key.type != BitmapLruCache.Key.TYPE_PROCEDURAL || UI.proceduralMissingAlbumArt)) {
				final ReleasableBitmapWrapper bitmap = cache.get(key);
				if (bitmap != null) {
					bitmap.addRef();
					return bitmap;
				}
			}
		}
		if (handler != null)
			handler.sendMessageAtTime(Message.obtain(handler, requestId, desiredSize, 0, listener), SystemClock.uptimeMillis());
		return null;
	}

	//Runs on the MAIN thread (song.albumId must only be written on the MAIN thread)
	//Returns the key that should be used when requesting song's album art (null means unknown)
	//Songs that cannot have an actual album art (such as HTTP songs) have their TYPE_PROCEDURAL
	//key computed and stored in song.albumId, which works as a cache (setting song.albumId to
	//null invalidates it, and must be done whenever title, artist or album change)
	public static BitmapLruCache.Key getAlbumArtKey(Song song) {
		BitmapLruCache.Key key = song.albumId;
		if (key == null && !song.validAlbumArt)
			song.albumId = key = getMissingAlbumArtKey(song);
		return key;
	}

	//Runs on ANY thread
	//Returns the TYPE_PROCEDURAL key used to indicate song has no actual album art
	public static BitmapLruCache.Key getMissingAlbumArtKey(Song song) {
		return proceduralKey(getProceduralSeed(song));
	}

	//Runs on ANY thread
	//Returns true if requesting an album art for key (obtained from getAlbumArtKey()) could
	//produce an image, either an actual one or a procedurally generated one
	public static boolean canAlbumArtBeFetched(BitmapLruCache.Key key) {
		return (key == null || key.type != BitmapLruCache.Key.TYPE_PROCEDURAL || UI.proceduralMissingAlbumArt);
	}

	//Runs on ANY thread
	public static BitmapLruCache.Key albumIdKey(long albumId) {
		return new BitmapLruCache.Key(BitmapLruCache.Key.TYPE_ALBUM_ID, albumId);
	}

	//Runs on ANY thread
	private static BitmapLruCache.Key proceduralKey(long seed) {
		return new BitmapLruCache.Key(BitmapLruCache.Key.TYPE_PROCEDURAL, seed);
	}

	//Runs on ANY thread
	private static boolean isValidProceduralSeedSource(String x) {
		return (x != null && x.length() > 0 && (x.length() > 1 || x.charAt(0) != '-'));
	}

	//Runs on ANY thread
	//HTTP songs use their artist, other songs use their album, artist or title (in this order)
	//The returned seed is never 0, as 0 means "no seed" in proceduralSeedForRequestId()
	private static long getProceduralSeed(boolean isHttp, String title, String artist, String album) {
		final String x;
		if (isHttp)
			x = (isValidProceduralSeedSource(artist) ? artist : title);
		else if (isValidProceduralSeedSource(album))
			x = album;
		else if (isValidProceduralSeedSource(artist))
			x = artist;
		else
			x = title;
		final long seed = DelaunayArtGenerator.fnv1a64((x == null) ? "" : x);
		return ((seed == 0) ? 1 : seed);
	}

	//Runs on ANY thread
	public static long getProceduralSeed(Song song) {
		return getProceduralSeed(song.isHttp, song.title, song.artist, song.album);
	}

	//Runs on ANY thread
	public static long getProceduralSeed(SongInfo songInfo) {
		return getProceduralSeed(songInfo.isHttp, songInfo.title, songInfo.artist, songInfo.album);
	}

	//Runs on the MAIN thread
	public void getAlbumArtForFile(int desiredSize, int requestId, AlbumArtFetcherListener listener) {
		if (handler != null) {
			//wait before actually trying to fetch the albumart, as this request could
			//soon be cancelled, for example, in a ListView being scrolled fast
			handler.sendMessageAtTime(Message.obtain(handler, requestId, desiredSize, 0, listener), SystemClock.uptimeMillis());
		}
	}

	//Runs on the MAIN thread
	public void cancelRequest(int requestId, AlbumArtFetcherListener listener) {
		if (handler != null)
			handler.removeMessages(requestId, listener);
	}
	
	//Runs on the MAIN thread

	/**
	 * Evict all bitmaps currently stored in the cache,
	 * without stopping the fetcher.
	 */
	public void purge() {
		synchronized (sync) {
			cacheGeneration++;
			if (cache != null)
				cache.evictAll();
		}
	}

	//Runs on the MAIN thread

	/**
	 * Clean the cache and clear the memory allocated
	 * to the canvas.
	 */
	public void stopAndCleanup() {
		synchronized (sync) {
			handler = null;
			if (cache != null) {
				cache.evictAll();
				cache = null;
			}
		}
		opts.mCancel = true;
		tempStorage = null;
		canvas = null;
		paint = null;
		if (looper != null) {
			looper.quit();
			looper = null;
		}
	}

	//Runs on the MAIN thread

	/**
	 * Generates a suggested requestId to be used
	 * with getAlbumArt()
	 */
	public int getNextRequestId() {
		return ++nextRequestId;
	}
}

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
package br.com.carlosrafaelgn.fplay.ui;

import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;
import android.view.ViewDebug.ExportedProperty;
import android.view.ViewParent;

import br.com.carlosrafaelgn.fplay.list.AlbumArtFetcher;
import br.com.carlosrafaelgn.fplay.list.BaseList;
import br.com.carlosrafaelgn.fplay.list.Song;
import br.com.carlosrafaelgn.fplay.ui.drawable.CoverDrawable;
import br.com.carlosrafaelgn.fplay.ui.drawable.TextIconDrawable;
import br.com.carlosrafaelgn.fplay.util.BitmapLruCache;
import br.com.carlosrafaelgn.fplay.util.ColorUtils;
import br.com.carlosrafaelgn.fplay.util.ReleasableBitmapWrapper;

public final class SongView extends View implements View.OnClickListener, View.OnLongClickListener, AlbumArtFetcher.AlbumArtFetcherListener, Handler.Callback {
	private Song song;
	private String ellipsizedTitle, ellipsizedArtist3, ellipsizedExtraInfo, numberAndCount;
	private int state, width, lengthX, lengthWidth, numberAndCountX, numberAndCountWidth, position, requestId, bitmapLeftPadding;
	private BaseList<Song> baseList;
	private Handler handler;
	private ReleasableBitmapWrapper albumArt;
	//the value of song.albumId when the current album art was requested
	private BitmapLruCache.Key requestedAlbumArtKey;
	private boolean pendingAlbumArtRequest;

	private int textX, currentX, leftMargin, rightMargin, rightMarginForDrawing;

	private static int albumArtHeight, height, titleY, lengthY, artistY, extraY, currentY, topMargin,
		httpTitleY, httpExtraY,
		numberAndCountColor, numberAndCountColorSelected, numberAndCountColorFocused, titlesp;

	public static int getViewHeight() {
		final int bottomMargin;
		if (UI.is3D) {
			topMargin = UI.controlSmallMargin;
			bottomMargin = UI.strokeSize;
		} else {
			topMargin = 0;
			bottomMargin = 0;
		}
		final int titlespBox, titlespYinBox;
		if (UI.albumArtSongList && !UI.isLargeScreen && !UI.largeTextIs22sp) {
			titlesp = UI._18sp;
			titlespBox = UI._18spBox;
			titlespYinBox = UI._18spYinBox;
		} else {
			titlesp = UI._Headingsp;
			titlespBox = UI._HeadingspBox;
			titlespYinBox = UI._HeadingspYinBox;
		}
		albumArtHeight = (UI._1dp << 1) + (UI.verticalMargin << 1) + titlespBox + UI._14spBox + ((Song.extraInfoMode == Song.EXTRA_TRACK_ARTIST_ALBUM) ? (UI._14spBox >> 2) : 0);
		height = albumArtHeight + topMargin + bottomMargin;
		titleY = UI.verticalMargin + titlespYinBox + topMargin;
		lengthY = UI.verticalMargin + UI._14spYinBox + topMargin;
		extraY = UI.verticalMargin + UI._1dp + titlespBox + UI._14spYinBox + topMargin;
		currentY = height - UI.defaultControlContentsSize - UI.controlXtraSmallMargin - bottomMargin;
		httpTitleY = titleY;
		httpExtraY = extraY;

		if (Song.extraInfoMode == Song.EXTRA_TRACK_ARTIST_ALBUM) {
			// Used with Song.extraInfoMode == Song.EXTRA_TRACK_ARTIST_ALBUM
			int space3 = UI._4dp >> 1;
			int usedHeight3 = titlespBox + space3 + UI._14spYinBox + space3 + UI._14spYinBox;
			if (usedHeight3 >= height) {
				space3 = UI._1dp;
				usedHeight3 = titlespBox + space3 + UI._14spYinBox + space3 + UI._14spYinBox;
				if (usedHeight3 >= height) {
					space3 = 0;
					usedHeight3 = titlespBox + space3 + UI._14spYinBox + space3 + UI._14spYinBox;
				}
			}

			int top3 = ((usedHeight3 >= height) ? 0 : ((height - usedHeight3) >> 1));

			// This is just to make the text look better... the math was right without it... :)
			if (top3 >= UI._4dp)
				top3 -= (UI._4dp >> 1);

			titleY = top3 + titlespYinBox;
			lengthY = titleY;
			artistY = top3 + titlespBox + space3 + UI._14spYinBox;
			extraY = top3 + titlespBox + space3 + UI._14spBox + space3 + UI._14spYinBox;
			httpTitleY = ((height - (titlespBox + UI._1dp + UI._14spBox)) >> 1) + titlespYinBox;
			httpExtraY = httpTitleY + UI._1dp + titlespBox;
		}

		//iconLeftPadding = leftMargin + ((albumArtHeight - UI.defaultControlContentsSize) >> 1);
		return height;
	}

	public SongView(Context context) {
		super(context);
		setOnClickListener(this);
		setOnLongClickListener(this);
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN)
			setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
		getViewHeight();
		computeHorizontalCoords();
		numberAndCountColor = ColorUtils.blend(UI.color_text_listitem, UI.color_list, 0.5f);
		numberAndCountColorSelected = ColorUtils.blend(UI.color_text_selected, UI.color_selected, 0.5f);
		numberAndCountColorFocused = ColorUtils.blend(UI.color_text_selected, UI.color_focused, 0.5f);
		super.setDrawingCacheEnabled(false);
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
			super.setDefaultFocusHighlightEnabled(false);
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
			super.setPointerIcon(PointerIcon.getSystemIcon(getContext(), PointerIcon.TYPE_HAND));
	}

	private void computeHorizontalCoords() {
		if (UI.is3D) {
			if (UI.songListScrollBarType == BgListView.SCROLLBAR_LARGE) {
				if (UI.scrollBarToTheLeft) {
					leftMargin = 0;
					rightMarginForDrawing = UI.controlSmallMargin;
				} else {
					leftMargin = UI.controlSmallMargin;
					rightMarginForDrawing = 0;
				}
			} else {
				leftMargin = UI.controlSmallMargin;
				rightMarginForDrawing = UI.controlSmallMargin;
			}
			rightMargin = rightMarginForDrawing + UI.strokeSize;
		} else {
			leftMargin = 0;
			rightMargin = 0;
			rightMarginForDrawing = 0;
		}

		textX = leftMargin + UI.controlMargin + (UI.albumArtSongList ? (height - ((Song.extraInfoMode == Song.EXTRA_TRACK_ARTIST_ALBUM) ? (UI._4dp >> 1) : 0)) : 0);

		//iconLeftPadding = leftMargin + ((albumArtHeight - UI.defaultControlContentsSize) >> 1);
	}

	private void processEllipsis() {
		final int w = lengthX - textX - UI.controlMargin;
		ellipsizedTitle = UI.ellipsizeText(song.title, titlesp, w, false);
		ellipsizedArtist3 = ((Song.extraInfoMode == Song.EXTRA_TRACK_ARTIST_ALBUM) ? UI.ellipsizeText(song.artist, UI._14sp, (numberAndCount == null) ? w : (numberAndCountX - textX - UI.controlMargin), false) : null);
		ellipsizedExtraInfo = UI.ellipsizeText(song.extraInfo, UI._14sp, (numberAndCount == null) ? w : (numberAndCountX - textX - UI.controlMargin), false);
	}

	//Called when the current song's metadata changes
	public void updateIfCurrent(AlbumArtFetcher albumArtFetcher) {
		if ((state & UI.STATE_CURRENT) != 0) {
			processEllipsis();
			//the metadata handler sets song.albumId to null when title or artist change (and the
			//notification may have already computed the new key by now), so request the album art
			//again if the key has changed, keeping the current one until the new one arrives
			if (UI.albumArtSongList && albumArtFetcher != null && song != null && requestedAlbumArtKey != null &&
				!requestedAlbumArtKey.equals(AlbumArtFetcher.getAlbumArtKey(song)))
				requestAlbumArt(albumArtFetcher, true);
			invalidate();
		}
	}

	//apparently there have been changes to Android, and it is forbidden to override getContentDescription() now...
	//@Override
	//public CharSequence getContentDescription() {
	//	if (song != null)
	//		return song.title;
	//	return super.getContentDescription();
	//}

	//@Override
	//public void onInitializeAccessibilityEvent(AccessibilityEvent event) {
	//	super.onInitializeAccessibilityEvent(event);
	//	event.setContentDescription(getContentDescription());
	//}

	public void setItemState(Song song, int position, int state, BaseList<Song> baseList, AlbumArtFetcher albumArtFetcher) {
		this.state = state; //(this.state & ~(UI.STATE_CURRENT | UI.STATE_SELECTED | UI.STATE_MULTISELECTED)) | state;
		this.position = position;
		this.baseList = baseList;
		//watch out, DO NOT use equals() in favor of speed!
		if (this.song != song) {
			this.song = song;
			if (UI.isAccessibilityManagerEnabled)
				setContentDescription(song.title);
			if (UI.albumArtSongList && albumArtFetcher != null) {
				requestAlbumArt(albumArtFetcher, false);
			}
		} else if (!UI.displaySongNumberAndCount) {
			return;
		}
		lengthWidth = (song.isHttp ? UI._14spBox : UI.measureText(song.length, UI._14sp));
		lengthX = width - lengthWidth - UI.controlMargin - rightMargin;
		if (!UI.displaySongNumberAndCount || ((state & UI.STATE_CURRENT) != 0)) {
			numberAndCount = null;
		} else {
			numberAndCount = (position + 1) + " / " + baseList.getCount();
			numberAndCountWidth = UI.measureText(numberAndCount, UI._14sp);
			numberAndCountX = width - numberAndCountWidth - UI.controlMargin - rightMargin;
		}
		processEllipsis();
	}

	//keepCurrentAlbumArt: keep displaying the current album art while the request is pending
	private void requestAlbumArt(AlbumArtFetcher albumArtFetcher, boolean keepCurrentAlbumArt) {
		if (pendingAlbumArtRequest) {
			//just to invalidate a possible response from albumArtFetcher
			pendingAlbumArtRequest = false;
			albumArtFetcher.cancelRequest(requestId, this);
			requestId++;
		}
		//a few devices detach views from the listview before recycling, hence attaching
		//them back to the window without recreating the object
		if (handler == null)
			handler = new Handler(Looper.getMainLooper(), this);
		final BitmapLruCache.Key albumArtKey = AlbumArtFetcher.getAlbumArtKey(song);
		requestedAlbumArtKey = albumArtKey;
		ReleasableBitmapWrapper newAlbumArt = null;
		if (AlbumArtFetcher.canAlbumArtBeFetched(albumArtKey)) {
			requestId = albumArtFetcher.getNextRequestId();
			newAlbumArt = albumArtFetcher.getAlbumArt(albumArtKey, albumArtHeight, requestId, this);
			pendingAlbumArtRequest = (newAlbumArt == null);
		}
		//handleMessage() will replace the current album art when the request completes
		if (keepCurrentAlbumArt && pendingAlbumArtRequest)
			return;
		if (albumArt != null)
			albumArt.release();
		albumArt = newAlbumArt;
		if (albumArt != null)
			bitmapLeftPadding = leftMargin + ((albumArtHeight - albumArt.width) >> 1);
	}

	@TargetApi(Build.VERSION_CODES.JELLY_BEAN)
	@Override
	public void setBackground(Drawable background) {
		super.setBackground(null);
	}

	@Override
	@Deprecated
	public void setBackgroundDrawable(Drawable background) {
		super.setBackgroundDrawable(null);
	}

	@Override
	public void setBackgroundResource(int resid) {
		super.setBackgroundResource(0);
	}

	@Override
	public void setBackgroundColor(int color) {
		super.setBackgroundResource(0);
	}

	@Override
	public Drawable getBackground() {
		return null;
	}

	@Override
	@ExportedProperty(category = "drawing")
	public boolean isOpaque() {
		return false;
	}

	@Override
	public boolean hasOverlappingRendering() {
		return (UI.is3D || (state != 0));
	}

	@Override
	protected void drawableStateChanged() {
		super.drawableStateChanged();
		state = UI.handleStateChanges(state, this) & (~UI.STATE_FOCUSED);
	}

	@Override
	protected void onFocusChanged(boolean gainFocus, int direction, Rect previouslyFocusedRect) {
		super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
		if (gainFocus) {
			final ViewParent parent = getParent();
			if (parent instanceof View)
				((View)parent).requestFocus();
		}
	}

	@Override
	protected int getSuggestedMinimumHeight() {
		return height;
	}

	@Override
	public int getMinimumHeight() {
		return height;
	}

	@Override
	protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
		setMeasuredDimension(getDefaultSize(0, widthMeasureSpec), height);
	}

	@Override
	protected void onSizeChanged(int w, int h, int oldw, int oldh) {
		super.onSizeChanged(w, h, oldw, oldh);
		if (width != w) {
			width = w;
			currentX = w - UI.defaultControlContentsSize - rightMargin;
			lengthX = w - lengthWidth - UI.controlMargin - rightMargin;
			if (numberAndCount != null)
				numberAndCountX = w - numberAndCountWidth - UI.controlMargin - rightMargin;
			processEllipsis();
		}
	}

	@Override
	protected void onDraw(Canvas canvas) {
		if (ellipsizedTitle == null)
			return;
		final int state = this.state | ((this.state & UI.STATE_SELECTED & BgListView.extraState) >>> 2);
		final int txtColor = (((state & ~UI.STATE_CURRENT) == 0) ? UI.color_text_listitem : UI.color_text_selected);
		final Rect rect = UI.rect;
		getDrawingRect(rect);
		rect.left += leftMargin;
		rect.top += topMargin;
		rect.right -= rightMarginForDrawing;
		UI.drawBgListItem(rect, canvas, state);
		if (UI.albumArtSongList) {
			if (albumArt != null && albumArt.bitmap != null) {
				canvas.drawBitmap(albumArt.bitmap, bitmapLeftPadding, topMargin + ((albumArtHeight - albumArt.height) >> 1), null);
			//} else if (song.isHttp) {
			//	TextIconDrawable.drawIcon(canvas, UI.ICON_RADIO, iconLeftPadding, topMargin + ((albumArtHeight - UI.defaultControlContentsSize) >> 1), UI.defaultControlContentsSize, ((state & ~UI.STATE_CURRENT) != 0) ? UI.color_text_selected : UI.color_text_listitem_secondary);
			} else if (!pendingAlbumArtRequest) {
				//let's try to use artist for radio stations first, because it usually does not
				//change as often as the album, which holds the song's path
				String name;
				if (song.isHttp && !song.isUserHttp) {
					name = song.artist;
					if (name == null || name.length() <= 1)
						name = song.album;
				} else {
					name = song.album;
				}
				CoverDrawable.drawCover(canvas, name == null || name.length() <= 1 ? song.title : name, leftMargin, topMargin, albumArtHeight);
			}
		}
		if ((state & UI.STATE_CURRENT) != 0)
			TextIconDrawable.drawIcon(canvas, UI.ICON_FPLAY, currentX, currentY, UI.defaultControlContentsSize, ((state & ~UI.STATE_CURRENT) == 0) ? UI.color_text_listitem_secondary : UI.color_text_selected);
		else if (numberAndCount != null)
			UI.drawText(canvas, numberAndCount, ((state & ~UI.STATE_CURRENT) == 0) ? numberAndCountColor : (((state & UI.STATE_FOCUSED) != 0 && (state & UI.STATE_HOVERED) == 0) ? numberAndCountColorFocused : numberAndCountColorSelected), UI._14sp, numberAndCountX, extraY);
		if (song.isHttp) {
			UI.drawText(canvas, ellipsizedTitle, txtColor, titlesp, textX, httpTitleY);
			TextIconDrawable.drawIcon(canvas, UI.ICON_RADIO, lengthX, UI.verticalMargin + topMargin, UI._14spBox, txtColor);
			UI.drawText(canvas, ellipsizedExtraInfo, txtColor, UI._14sp, textX, httpExtraY);
		} else {
			UI.drawText(canvas, ellipsizedTitle, txtColor, titlesp, textX, titleY);
			UI.drawText(canvas, song.length, txtColor, UI._14sp, lengthX, lengthY);
			if (ellipsizedArtist3 != null)
				UI.drawText(canvas, ellipsizedArtist3, txtColor, UI._14sp, textX, artistY);
			UI.drawText(canvas, ellipsizedExtraInfo, txtColor, UI._14sp, textX, extraY);
		}
	}

	@Override
	protected void dispatchSetPressed(boolean pressed) {
	}

	@Override
	protected void onDetachedFromWindow() {
		//just to invalidate a possible response from albumArtFetcher
		pendingAlbumArtRequest = false;
		requestId++;
		handler = null;
		if (albumArt != null) {
			albumArt.release();
			albumArt = null;
		}
		requestedAlbumArtKey = null;
		song = null;
		ellipsizedTitle = null;
		ellipsizedExtraInfo = null;
		baseList = null;
		super.onDetachedFromWindow();
	}

	@Override
	public void onClick(View view) {
		BaseList.ItemClickListener itemClickListener;
		if (baseList != null && (itemClickListener = baseList.getItemClickListener()) != null)
			itemClickListener.onItemClicked(position);
	}

	@Override
	public boolean onLongClick(View view) {
		BaseList.ItemClickListener itemClickListener;
		if (baseList != null && (itemClickListener = baseList.getItemClickListener()) != null)
			itemClickListener.onItemLongClicked(position);
		return true;
	}

	@TargetApi(Build.VERSION_CODES.ICE_CREAM_SANDWICH)
	@Override
	public boolean onGenericMotionEvent(MotionEvent event) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.ICE_CREAM_SANDWICH &&
			((event.getButtonState() & (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_TERTIARY | MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0) &&
			(event.getActionMasked() == MotionEvent.ACTION_DOWN || event.getActionMasked() == MotionEvent.ACTION_UP)) {
			if (event.getActionMasked() == MotionEvent.ACTION_DOWN)
				onLongClick(this);
			return true;
		}
		return super.onGenericMotionEvent(event);
	}

	//Runs on a SECONDARY thread
	@Override
	public void albumArtFetched(ReleasableBitmapWrapper bitmap, int requestId) {
		//check if we have already been removed from the window
		final Handler h = handler;
		if (requestId != this.requestId || h == null)
			return;
		if (bitmap != null)
			bitmap.addRef();
		h.sendMessageAtTime(Message.obtain(h, requestId, bitmap), SystemClock.uptimeMillis());
	}

	//Runs on a SECONDARY thread
	@Override
	public BitmapLruCache.Key albumIdForRequestId(int requestId) {
		//song.albumId must not be written here (getAlbumArtKey() was already called by setItemState())
		final Song song = this.song;
		return ((requestId == this.requestId && song != null) ? song.albumId : null);
	}

	//Runs on a SECONDARY thread
	@Override
	public String fileUriForRequestId(int requestId) {
		final Song song = this.song;
		return ((requestId == this.requestId && song != null) ? song.path : null);
	}

	//Runs on a SECONDARY thread
	@Override
	public long artistIdForRequestId(int requestId) {
		return 0;
	}

	//Runs on a SECONDARY thread
	@Override
	public long proceduralSeedForRequestId(int requestId) {
		final Song song = this.song;
		return ((requestId == this.requestId && song != null) ? AlbumArtFetcher.getProceduralSeed(song) : 0);
	}

	//Runs on the MAIN thread
	@Override
	public boolean handleMessage(Message msg) {
		final ReleasableBitmapWrapper bitmap = (ReleasableBitmapWrapper)msg.obj;
		msg.obj = null;
		//check if we have already been removed from the window
		if (msg.what != requestId || handler == null || bitmap == null || song == null) {
			if (bitmap != null)
				bitmap.release();
			if (albumArt != null) {
				albumArt.release();
				albumArt = null;
			}
			if (msg.what == requestId) {
				pendingAlbumArtRequest = false;
				if (handler != null && song != null) {
					//mark the song as having no actual album art, unless song.albumId has changed
					//since the request (or it was already marked)
					if (song.albumId == requestedAlbumArtKey && (song.albumId == null || song.albumId.type != BitmapLruCache.Key.TYPE_PROCEDURAL))
						song.albumId = requestedAlbumArtKey = AlbumArtFetcher.getMissingAlbumArtKey(song);
					invalidate();
				}
			}
			return true;
		}
		pendingAlbumArtRequest = false;
		if (albumArt != null)
			albumArt.release();
		albumArt = bitmap;
		//bitmap.albumId is a TYPE_PROCEDURAL key when the actual album art is missing, but do not
		//store it if song.albumId has changed since the request (it would be outdated)
		if (song.albumId == requestedAlbumArtKey)
			song.albumId = requestedAlbumArtKey = bitmap.albumId;
		bitmapLeftPadding = leftMargin + ((albumArtHeight - bitmap.width) >> 1);
		invalidate();
		return true;
	}
}

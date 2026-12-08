package com.haligali.messenger.ui;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import java.util.ArrayList;
import java.util.List;

public class RecordingViewModel extends ViewModel {
    private final MutableLiveData<RecordingState> state = new MutableLiveData<>(RecordingState.IDLE);
    private final MutableLiveData<List<Integer>> amplitudes = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<Long> elapsedMs = new MutableLiveData<>(0L);
    private final MutableLiveData<Boolean> cancelRequested = new MutableLiveData<>(false);

    public LiveData<RecordingState> getState() { return state; }
    public LiveData<List<Integer>> getAmplitudes() { return amplitudes; }
    public LiveData<Long> getElapsedMs() { return elapsedMs; }
    public LiveData<Boolean> getCancelRequested() { return cancelRequested; }

    public void setState(RecordingState s) { state.setValue(s); }
    public void setAmplitudes(List<Integer> a) { amplitudes.setValue(a); }
    public void setElapsedMs(long ms) { elapsedMs.setValue(ms); }
    public void requestCancel() { cancelRequested.setValue(true); }
    public void clearCancel() { cancelRequested.setValue(false); }
}

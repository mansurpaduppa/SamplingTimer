# Sampling Timer v2

Kotlin native (Compose) Android app: increment sampling timer per lot for coal loading.

- Interval = lot tonnage / (sub-lots x increments); schedule is placed on tonnage, the countdown is estimated from the loading rate
- Optional random start within the first interval of each sub-lot (systematic sampling)
- Stoppage pauses the timer; loading-rate changes and actual tonnage sync (belt scale / draft) recompute the schedule
- Alarm (10 sounds, default "G. Alarm digital") plus vibration, on the ALARM stream, runs with the screen off via a foreground service; "Diambil" action in the notification
- Log per increment (time, tonnage, sub-lot, barge, sample bag, remark) + events; export as WhatsApp text or CSV (Download/SamplingTimer)
- Progress is saved and restored if the app is closed

v2 adds: manual mode (increment every X minutes: 15/30/45/60/90/120 or custom, optional target, fixed schedule, interval can be changed mid-way), "Selesai sampling" button, header text "special for Om Misdi / created by GrandLimau".

Build: GitHub Actions (same 4 signing secrets as WifiFileTransfer).

Tel: @GrandLimau42

# Raw experiment datasets

Keep each participant/device set in its own folder. Do not combine exports from different
scanners: each app export already contains all attempts saved on that scanner, and device
metadata belongs with that dataset.

Current dataset:

- `seth-honor-eln2-l29-android16/` - Seth's scanner export and device notes.

For another participant, create a separate folder (for example
`friend-device-model-android-version/`) and copy that scanner's latest `runs.csv` and
`observations.csv` into it unchanged. Add a `device-details.md` file with the scanner model,
Android version, advertiser models/roles, and any relevant device-check results. Rename image
evidence descriptively and keep it with the matching dataset.

## Analyze one dataset

Run from the project folder, replacing the folder name as needed:

```powershell
.venv\Scripts\python analysis\analyze.py data\raw\seth-honor-eln2-l29-android16 --out results\seth-honor-eln2-l29-android16
```

Open that results folder's `summary.md` first. The analyzer also creates CSV tables and PNG
plots there. Keep each participant's output in a correspondingly named results subfolder.

Each export already contains every attempt recorded on its scanner, so use only the latest
export for that scanner. Never edit the raw CSVs by hand; preserve them unchanged.

# Raw data goes here

Copy the two files from the scanner's **latest** export (`Download/BLECount/export_<date>_<time>/`) into this folder:

- `runs.csv`
- `observations.csv`

Then run, from the project folder:

```powershell
.venv\Scripts\python analysis\analyze.py data\raw --out results
```

Each export already contains every attempt recorded on the scanner, so use only the latest one.
Never edit these files by hand. They are your raw measurements and belong in the data package unchanged.

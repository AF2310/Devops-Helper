Simple Windows Forms app for checking .NET projects. It scans a folder, finds `.sln` and `.csproj` files, runs restore/build/test, and saves a JSON report for each target.

##  Features
- Pick a folder containing .NET projects or solutions.
- Locate `.sln` and `.csproj` files via `ProjectScanner`.
- Run restore/build/test sequences via `BuildOrchestrator` and `CommandRunner`.
- Collect status and output in `ResultReport`.
- Save results to JSON using `ReportWriter`.
- Remember the last folder via `AppSettings`.


```powershell
# Build the project 
dotnet build Assignment6\Assignment6.csproj

# Run the Windows Forms app 
dotnet run --project Assignment6\Assignment6.csproj

# Run in Release configuration
dotnet run --project Assignment6\Assignment6.csproj --configuration Release

# Clean artifacts
dotnet clean Assignment6\Assignment6.csproj

# Restore  packages only
dotnet restore Assignment6\Assignment6.csproj



```


## Schedule
- 2026-05-25: Project structure based on the diagram and UI skeleton (`MainForm`, settings).
- 2026-05-26: Implemented `ProjectScanner` and `CommandRunner`.
- 2026-06-30: Implemented `BuildOrchestrator` sequence and `ResultReport`.
- 2026-06-31: Wired UI to orchestrator and implemented `ReportWriter`.
- 2026-06-01: Adding validation, error handling.
- 2026-06-02: more manual input checks and warning fixes.
- 2026-06-03/04/05: Final cleanup and documentation.


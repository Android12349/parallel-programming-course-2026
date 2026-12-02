param(
    [ValidateSet('check', 'benchmark', 'all')]
    [string]$Action = 'all'
)

$ErrorActionPreference = 'Stop'

function Assert-ExitCode([string]$Step) {
    if ($LASTEXITCODE -ne 0) { throw "$Step failed with exit code $LASTEXITCODE" }
}

if ($Action -ne 'check') {
    python -c "import matplotlib"
    Assert-ExitCode 'Importing matplotlib (install it with python -m pip install matplotlib)'
}

Push-Location $PSScriptRoot
try {
    New-Item -ItemType Directory -Force out, results | Out-Null
    $schedule = '../data/schedule.bin'
    $queries = '../data/queries.txt'
    $expectedHash = 'C0523277C3F260F3482C2947CD3E08F882904186CC79D3A20E6194A5D2E0DA7D'
    if (-not (Test-Path -LiteralPath $schedule)) {
        java tools/Gen.java --seed 2026 --out out/generated-data
        Assert-ExitCode 'Generating the schedule'
        $generated = 'out/generated-data/schedule.bin'
        if ((Get-FileHash -LiteralPath $generated -Algorithm SHA256).Hash -ne $expectedHash) {
            throw 'The generated schedule does not match the SHA-256 from the assignment'
        }
        Move-Item -LiteralPath $generated -Destination $schedule
    } elseif ((Get-FileHash -LiteralPath $schedule -Algorithm SHA256).Hash -ne $expectedHash) {
        throw 'schedule.bin does not match the SHA-256 from the assignment. Move it aside and rerun.'
    }

    $javaSources = @(Get-ChildItem src -Recurse -Filter '*.java' | ForEach-Object FullName)
    if ($Action -ne 'benchmark') {
        $javaSources += (Resolve-Path test/lab3/Stage1Test.java).Path
    }
    javac --release 21 -d out $javaSources
    Assert-ExitCode 'Compiling Java sources'

    if ($Action -ne 'benchmark') {
        java -cp out lab3.Stage1Test out/stage1-test.bin
        Assert-ExitCode 'Running Stage1Test'
        foreach ($mode in 'seq', 'static', 'forkjoin') {
            Write-Output "Checking $mode"
            $outputFile = "results/$mode.txt"
            java -Xmx1g -cp out lab3.Stage1Main $schedule $queries --mode $mode |
                Set-Content -Encoding ascii $outputFile
            Assert-ExitCode "Running $mode"
            java tools/Stage1Check.java $outputFile ../data/expected-stage1.txt
            Assert-ExitCode "Checking $mode"
        }
    }

    if ($Action -ne 'check') {
        java -Xmx1g -cp out lab3.Stage1Benchmark $schedule $queries results
        Assert-ExitCode 'Measuring stage 1'
        python tools/plot_stage1.py results
        Assert-ExitCode 'Drawing the stage 1 graphs'
    }
} finally {
    Pop-Location
}

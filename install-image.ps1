$ErrorActionPreference = 'Stop'

$repositoryRoot = $PSScriptRoot

docker build `
  --tag acorn:latest `
  --file (Join-Path $repositoryRoot 'Dockerfile') `
  $repositoryRoot

docker image inspect acorn:latest | Out-Null
Write-Host 'Installed Docker image acorn:latest'

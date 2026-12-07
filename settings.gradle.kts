rootProject.name = "worldline"

include(":worldline-api")
project(":worldline-api").projectDir = file("publish/worldline-api")

include(":worldline-engine")
project(":worldline-engine").projectDir = file("publish/worldline-engine")

include(":worldline-spec")
project(":worldline-spec").projectDir = file("publish/worldline-spec")

include(":worldline-runner")
project(":worldline-runner").projectDir = file("publish/worldline-runner")

include(":worldline-cli")
project(":worldline-cli").projectDir = file("publish/worldline-cli")

include(":worldline-provider-b173-server-lifecycle")
project(":worldline-provider-b173-server-lifecycle").projectDir =
    file("publish/worldline-provider-b173-server-lifecycle")

include(":worldline-provider-b173-client")
project(":worldline-provider-b173-client").projectDir =
    file("publish/worldline-provider-b173-client")

include(":worldline-provider-stationapi")
project(":worldline-provider-stationapi").projectDir =
    file("publish/worldline-provider-stationapi")

include(":worldline-provider-modloader-forge")
project(":worldline-provider-modloader-forge").projectDir =
    file("publish/worldline-provider-modloader-forge")

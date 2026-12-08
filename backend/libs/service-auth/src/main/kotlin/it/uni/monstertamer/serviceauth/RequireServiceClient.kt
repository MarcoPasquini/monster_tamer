package it.uni.monstertamer.serviceauth

@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class RequireServiceClient(
    val audience: String,
    val scope: String,
    val clients: Array<String> = [],
)

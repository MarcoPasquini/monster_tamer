package it.uni.monstertamer.serviceauth

@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class RequireGameAccess(
    vararg val scopes: String = [],
)

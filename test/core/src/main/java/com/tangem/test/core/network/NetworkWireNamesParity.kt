@file:RemoveWithToggle("AND_20241_KOTLINX_NETWORK_ENABLED")

package com.tangem.test.core.network

import com.google.common.truth.Truth.assertWithMessage
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.serialization.Transient
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.serializer
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.WildcardType
import kotlin.reflect.KClass
import kotlin.reflect.KParameter
import kotlin.reflect.KProperty1
import kotlin.reflect.KType
import kotlin.reflect.KTypeParameter
import kotlin.reflect.KTypeProjection
import kotlin.reflect.full.createType
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.hasAnnotation
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor
import kotlin.reflect.full.withNullability
import kotlin.reflect.jvm.javaField
import com.squareup.moshi.Json as MoshiJson

/**
 * Asserts that kotlinx reads and writes every property and enum value reachable from the bodies and responses of
 * [api] under the name Moshi uses, so a `@Json` without the matching `@SerialName` fails here.
 */
fun assertWireNamesLikeMoshi(api: KClass<*>, json: Json = NetworkJsonFactory.create()) {
    val checker = WireNamesChecker(json)

    api.java.methods
        .filter { Modifier.isAbstract(it.modifiers) }
        .flatMap { it.serializedTypes() }
        .mapNotNull { it.toKType() }
        .forEach(checker::check)

    assertWithMessage("kotlinx names differ from Moshi in ${api.simpleName}").that(checker.mismatches).isEmpty()
}

private class WireNamesChecker(private val json: Json) {

    val mismatches = mutableSetOf<String>()

    private val visited = mutableSetOf<String>()

    fun check(type: KType) {
        visit(type = type, descriptor = json.serializersModule.serializer(type).descriptor, bindings = emptyMap())
    }

    private fun visit(type: KType, descriptor: SerialDescriptor, bindings: Map<KTypeParameter, KType>) {
        val resolved = type.resolve(bindings) ?: return
        val kClass = resolved.classifier as? KClass<*> ?: return
        if (!visited.add("${resolved.withNullability(false)} as ${descriptor.serialName}")) return

        when {
            kClass.java.isEnum -> checkEnum(kClass, resolved, descriptor)
            descriptor.kind == StructureKind.CLASS || descriptor.kind == StructureKind.OBJECT -> {
                checkClass(kClass, resolved, descriptor)
            }
            descriptor.kind == StructureKind.LIST -> visitArgument(resolved, index = 0, descriptor)
            descriptor.kind == StructureKind.MAP -> visitArgument(resolved, index = 1, descriptor)
        }
    }

    private fun checkClass(kClass: KClass<*>, type: KType, descriptor: SerialDescriptor) {
        val properties = kClass.primaryConstructor?.parameters.orEmpty().map { parameter ->
            parameter to kClass.memberProperties.firstOrNull { it.name == parameter.name }
        }
        val moshiNames = properties.mapNotNull { (parameter, property) -> moshiName(parameter, property) }
        val kotlinxProperties = properties.filterNot { (_, property) -> property?.hasAnnotation<Transient>() == true }

        report(kClass, moshiNames = moshiNames, kotlinxNames = descriptor.elementNames.toList())

        val bindings = kClass.typeParameters.zip(type.arguments)
            .mapNotNull { (parameter, argument) -> argument.type?.let { parameter to it } }
            .toMap()
        kotlinxProperties.take(descriptor.elementsCount).forEachIndexed { index, (parameter, _) ->
            visit(type = parameter.type, descriptor = descriptor.getElementDescriptor(index), bindings = bindings)
        }
    }

    private fun checkEnum(kClass: KClass<*>, type: KType, descriptor: SerialDescriptor) {
        val constants = kClass.java.enumConstants.filterIsInstance<Enum<*>>()
        val moshiNames = constants.map { constant ->
            kClass.java.getField(constant.name).getAnnotation(MoshiJson::class.java)?.name ?: constant.name
        }
        // A fallback or strict enum serializer is not of ENUM kind, so it is asked for the names instead
        val kotlinxNames = if (descriptor.kind == SerialKind.ENUM) {
            descriptor.elementNames.toList()
        } else {
            val serializer = json.serializersModule.serializer(type.withNullability(false))
            constants.map { json.encodeToJsonElement(serializer, it).jsonPrimitive.content }
        }

        report(kClass, moshiNames = moshiNames, kotlinxNames = kotlinxNames)
    }

    private fun visitArgument(type: KType, index: Int, descriptor: SerialDescriptor) {
        val argument = type.arguments.getOrNull(index)?.type ?: return
        visit(type = argument, descriptor = descriptor.getElementDescriptor(index), bindings = emptyMap())
    }

    private fun report(kClass: KClass<*>, moshiNames: List<String>, kotlinxNames: List<String>) {
        if (moshiNames != kotlinxNames) mismatches += "${kClass.qualifiedName}: Moshi $moshiNames, kotlinx $kotlinxNames"
    }

    /** Returns `null` for a property Moshi skips. */
    private fun moshiName(parameter: KParameter, property: KProperty1<out Any, *>?): String? {
        val field = property?.javaField
        val annotation = parameter.findAnnotation<MoshiJson>()
            ?: property?.findAnnotation<MoshiJson>()
            ?: field?.getAnnotation(MoshiJson::class.java)

        if (annotation?.ignore == true || field != null && Modifier.isTransient(field.modifiers)) return null

        return annotation?.name?.takeUnless { it == MoshiJson.UNSET_NAME } ?: parameter.name
    }
}

private fun KType.resolve(bindings: Map<KTypeParameter, KType>): KType? = when (val classifier = classifier) {
    is KTypeParameter -> bindings[classifier]?.let { if (isMarkedNullable) it.withNullability(true) else it }
    is KClass<*> -> classifier.createType(
        arguments = arguments.map { argument ->
            val resolved = argument.type?.resolve(bindings) ?: return@map KTypeProjection.STAR
            KTypeProjection(argument.variance, resolved)
        },
        nullable = isMarkedNullable,
    )
    else -> null
}

private fun Type.toKType(): KType? = when (this) {
    is Class<*> -> kotlin.createType(kotlin.typeParameters.map { KTypeProjection.STAR })
    is ParameterizedType -> (rawType as? Class<*>)?.kotlin?.createType(
        actualTypeArguments.map { argument -> KTypeProjection.invariant(argument.toKType() ?: return null) },
    )
    is WildcardType -> upperBounds.first().toKType()
    else -> null
}
package no.novari.flyt.isygraving.gateway.instance.mapping

import no.novari.flyt.gateway.instance.exception.AbstractInstanceRejectedException

class MissingMainDocumentException(
    message: String,
) : AbstractInstanceRejectedException(message)

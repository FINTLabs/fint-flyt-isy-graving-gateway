package no.novari.flyt.isygraving.gateway.instance.mapping

import no.novari.flyt.gateway.instance.exception.AbstractInstanceRejectedException

class MultipleMainDocumentsException(
    message: String,
) : AbstractInstanceRejectedException(message)

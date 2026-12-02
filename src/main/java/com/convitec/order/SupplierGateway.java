package com.convitec.order;

/**
 * Sends reservation messages to other branches and waits for the answer,
 * including the 5 second timeout and resends. Implemented by the messaging
 * layer. Methods should return NO_RESPONSE instead of throwing when the
 * branch cannot be reached. The same reservation id must always be used for the
 * same reservation, so repeated messages are harmless.
 */
public interface SupplierGateway {

    enum Result {
        /** reserve: units set aside. confirm: units taken out of stock. release: units freed. */
        ACCEPTED,
        /** The branch answered but did not do it (not enough units, unknown product...). */
        REJECTED,
        /** No answer: the real state at that branch is unknown. */
        NO_RESPONSE
    }

    final class Reply {
        private final Result result;
        private final String reason;

        private Reply(Result result, String reason) {
            this.result = result;
            this.reason = reason;
        }

        public static Reply accepted() {
            return new Reply(Result.ACCEPTED, null);
        }

        public static Reply rejected(String reason) {
            return new Reply(Result.REJECTED, reason);
        }

        public static Reply noResponse(String reason) {
            return new Reply(Result.NO_RESPONSE, reason);
        }

        public Result getResult() {
            return result;
        }

        public String getReason() {
            return reason;
        }
    }

    Reply reserve(String branchCode, String orderId, String reservationId,
                  String productCode, int quantity);

    Reply confirm(String branchCode, String orderId, String reservationId);

    Reply release(String branchCode, String orderId, String reservationId);
}

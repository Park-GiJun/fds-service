#[derive(Debug, Clone, PartialEq, Eq)]
pub struct EchoMessageCommand {
    pub message: String,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct EchoMessageResult {
    pub message: String,
}

#[derive(Debug, Clone, Copy, Default)]
pub struct EchoCommandHandler;

impl EchoCommandHandler {
    pub fn echo_message(&self, command: EchoMessageCommand) -> EchoMessageResult {
        EchoMessageResult {
            message: command.message,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn returns_message_as_is() {
        let result = EchoCommandHandler.echo_message(EchoMessageCommand {
            message: "안녕 @everyone".to_owned(),
        });

        assert_eq!(result.message, "안녕 @everyone");
    }
}

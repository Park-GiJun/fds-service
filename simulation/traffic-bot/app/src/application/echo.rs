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

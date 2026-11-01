use traffic_bot::application::echo::{EchoCommandHandler, EchoMessageCommand};

#[test]
fn returns_message_as_is() {
    let result = EchoCommandHandler.echo_message(EchoMessageCommand {
        message: "안녕 @everyone".to_owned(),
    });

    assert_eq!(result.message, "안녕 @everyone");
}

#include <sstream>

int main() {
    std::stringbuf buf;
    return (buf.pubsync() == 0) ? 0 : 1;
}

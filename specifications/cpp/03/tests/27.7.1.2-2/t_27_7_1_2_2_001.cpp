#include <sstream>

int main() {
    std::stringbuf buf;
    buf.str("hello");
    return (buf.str() == "hello") ? 0 : 1;
}

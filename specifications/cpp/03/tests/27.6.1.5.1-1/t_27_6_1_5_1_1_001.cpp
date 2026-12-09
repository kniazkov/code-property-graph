#include <sstream>

int main() {
    std::stringbuf buf;
    std::iostream io(&buf);
    return (io.rdbuf() == &buf) ? 0 : 1;
}

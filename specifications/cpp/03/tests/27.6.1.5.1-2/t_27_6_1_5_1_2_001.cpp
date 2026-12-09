#include <sstream>

int main() {
    std::stringbuf buf;
    std::iostream io(&buf);
    return (io.rdbuf() == &buf && io.gcount() == 0) ? 0 : 1;
}

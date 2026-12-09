#include <sstream>

static std::ios& f(std::ios& io) {
    return io;
}

int main() {
    std::ostringstream os;
    os << f;
    return 0;
}

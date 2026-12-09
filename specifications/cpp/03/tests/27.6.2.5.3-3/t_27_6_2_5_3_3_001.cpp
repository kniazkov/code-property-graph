#include <sstream>

static std::ios& f(std::ios& io) {
    return io;
}

int main() {
    std::ostringstream os;
    std::ostream& r = (os << f);
    return (&r == &os) ? 0 : 1;
}

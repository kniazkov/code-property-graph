#include <sstream>

static std::ostream& f(std::ostream& os) {
    return os;
}

int main() {
    std::ostringstream os;
    std::ostream& r = (os << f);
    return (&r == &os) ? 0 : 1;
}

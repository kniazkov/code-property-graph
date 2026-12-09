#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream& r = (os << 42);
    return (&r == &os) ? 0 : 1;
}

#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream& r = (os << std::dec);
    return (&r == &os) ? 0 : 1;
}

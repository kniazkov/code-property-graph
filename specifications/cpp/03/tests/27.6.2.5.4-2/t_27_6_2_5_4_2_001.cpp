#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream& r = (os << 'A');
    return (&r == &os) ? 0 : 1;
}

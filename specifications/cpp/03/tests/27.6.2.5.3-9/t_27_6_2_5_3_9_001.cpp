#include <sstream>

int main() {
    std::stringbuf src("a");
    std::ostringstream os;
    std::ostream& r = (os << &src);
    return (&r == &os) ? 0 : 1;
}

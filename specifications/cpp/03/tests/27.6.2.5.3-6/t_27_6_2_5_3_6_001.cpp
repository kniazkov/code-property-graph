#include <sstream>

int main() {
    std::stringbuf src("abc");
    std::ostringstream os;
    os << &src;
    return (os.str() == "abc") ? 0 : 1;
}

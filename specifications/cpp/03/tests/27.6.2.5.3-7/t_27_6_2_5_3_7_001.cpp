#include <sstream>

int main() {
    std::stringbuf src("xyz");
    std::ostringstream os;
    os << &src;
    return (os.str() == "xyz") ? 0 : 1;
}

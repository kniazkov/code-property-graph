#include <sstream>

int main() {
    std::stringbuf src("");
    std::ostringstream os;
    os << &src;
    return (os.rdstate() & std::ios_base::failbit) ? 0 : 1;
}

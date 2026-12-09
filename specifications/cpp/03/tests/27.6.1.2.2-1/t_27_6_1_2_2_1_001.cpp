#include <sstream>

int main() {
    std::istringstream is("100000");
    short s = 0;
    is >> s;
    return (is.rdstate() & std::ios_base::failbit) ? 0 : 1;
}

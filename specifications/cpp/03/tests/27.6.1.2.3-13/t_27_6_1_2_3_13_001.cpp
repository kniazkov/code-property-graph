#include <sstream>

int main() {
    std::istringstream is("abc");
    std::streambuf* sb = 0;
    is >> sb;
    return (is.rdstate() & std::ios_base::failbit) ? 0 : 1;
}

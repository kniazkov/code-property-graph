#include <istream>

int main() {
    std::istream is(0);
    return (is.rdstate() & std::ios_base::badbit) ? 0 : 1;
}

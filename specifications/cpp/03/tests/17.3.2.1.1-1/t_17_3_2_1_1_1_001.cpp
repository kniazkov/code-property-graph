#include <cassert>
#include <ios>

int main() {
    std::ios_base::seekdir d = std::ios_base::beg;
    assert(d == std::ios_base::beg);
    return 0;
}

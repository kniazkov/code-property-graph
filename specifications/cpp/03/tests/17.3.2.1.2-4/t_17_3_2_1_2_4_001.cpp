#include <cassert>
#include <ios>

int main() {
    std::ios_base::fmtflags f = static_cast<std::ios_base::fmtflags>(0);
    f |= std::ios_base::hex;
    assert((f & std::ios_base::hex) != 0);
    f &= ~std::ios_base::hex;
    assert((f & std::ios_base::hex) == 0);
    return 0;
}

#include <cassert>
#include <ios>

int main() {
    std::ios_base::fmtflags f =
        std::ios_base::hex | std::ios_base::showbase;
    assert((f & std::ios_base::hex) != 0);
    return 0;
}

#include <cassert>
#include <ios>

int main() {
    assert((std::ios_base::hex & std::ios_base::hex) != 0);
    assert((std::ios_base::hex & std::ios_base::dec) == 0);
    return 0;
}

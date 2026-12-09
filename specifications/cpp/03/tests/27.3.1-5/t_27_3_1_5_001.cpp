#include <cassert>
#include <iostream>

int main() {
    assert((std::cerr.flags() & std::ios_base::unitbuf) != 0);
    return 0;
}

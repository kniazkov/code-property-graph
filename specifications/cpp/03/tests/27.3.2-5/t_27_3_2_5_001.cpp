#include <cassert>
#include <iostream>

int main() {
    assert((std::wcerr.flags() & std::ios_base::unitbuf) != 0);
    return 0;
}

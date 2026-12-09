#include <cassert>
#include <iostream>

int main() {
    assert(std::wcin.tie() == &std::wcout);
    return 0;
}

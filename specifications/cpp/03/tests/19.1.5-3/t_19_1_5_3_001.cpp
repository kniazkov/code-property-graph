#include <cassert>
#include <cstring>
#include <stdexcept>

int main() {
    std::out_of_range e("abc");
    assert(std::strcmp(e.what(), "abc") == 0);
    return 0;
}

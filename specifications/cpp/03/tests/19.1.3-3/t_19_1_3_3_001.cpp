#include <cassert>
#include <cstring>
#include <stdexcept>

int main() {
    std::invalid_argument e("abc");
    assert(std::strcmp(e.what(), "abc") == 0);
    return 0;
}

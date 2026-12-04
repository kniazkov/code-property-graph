#include <cassert>
#include <cstring>

int main() {
    assert(__cplusplus == 199711L);
    assert(__LINE__ > 0);
    assert(std::strlen(__FILE__) > 0);
    assert(std::strlen(__DATE__) > 0);
    assert(std::strlen(__TIME__) > 0);
    return 0;
}

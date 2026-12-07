#include <cassert>
#include <string>

int main() {
    assert(('a' + std::string("bc")) == "abc");
    return 0;
}

#include <cassert>
#include <string>

int main() {
    assert(("ab" + std::string("cd")) == "abcd");
    return 0;
}

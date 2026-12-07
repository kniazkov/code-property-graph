#include <cassert>
#include <string>

int main() {
    assert((std::string("ab") + std::string("cd")) == "abcd");
    return 0;
}

#include <cassert>
#include <string>

int main() {
    assert(std::string("ab") <= "ab");
    return 0;
}

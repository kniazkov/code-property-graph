#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    assert(s.at(1) == 'b');
    return 0;
}

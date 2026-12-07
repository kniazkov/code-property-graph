#include <cassert>
#include <string>

int main() {
    std::string s(3, 'x');
    assert(s == "xxx");
    return 0;
}

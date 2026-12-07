#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.find_last_of('b') == 4);
    return 0;
}

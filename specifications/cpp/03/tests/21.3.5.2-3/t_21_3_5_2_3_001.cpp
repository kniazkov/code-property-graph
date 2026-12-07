#include <cassert>
#include <stdexcept>
#include <string>

int main() {
    std::string s("ab");
    std::string t("cd");
    bool threw = false;
    try {
        s.append(t, 10);
    } catch (std::out_of_range&) {
        threw = true;
    }
    assert(threw);
    return 0;
}

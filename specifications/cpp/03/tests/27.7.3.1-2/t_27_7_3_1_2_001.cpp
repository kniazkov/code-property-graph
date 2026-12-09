#include <sstream>

int main() {
    std::ostringstream os("abc");
    return (os.str() == "abc") ? 0 : 1;
}

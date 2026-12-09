#include <sstream>

int main() {
    std::ostringstream os;
    os.write("abc", 3);
    return (os.str() == "abc") ? 0 : 1;
}

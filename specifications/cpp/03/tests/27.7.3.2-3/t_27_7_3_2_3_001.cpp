#include <sstream>

int main() {
    std::ostringstream os;
    os.str("hello");
    return (os.str() == "hello") ? 0 : 1;
}

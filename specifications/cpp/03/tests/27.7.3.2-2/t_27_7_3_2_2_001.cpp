#include <sstream>

int main() {
    std::ostringstream os("xyz");
    return (os.str() == "xyz") ? 0 : 1;
}

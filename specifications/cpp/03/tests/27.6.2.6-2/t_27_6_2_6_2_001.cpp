#include <sstream>

int main() {
    std::ostringstream os;
    os.put('z');
    return (os.str() == "z") ? 0 : 1;
}

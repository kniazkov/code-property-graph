#include <sstream>

int main() {
    std::ostringstream os;
    os.fill('*');
    return (os.fill() == '*') ? 0 : 1;
}

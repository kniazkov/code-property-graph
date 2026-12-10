#include <exception>
int main() {
    bool active = false;
    try { throw 1; }
    catch (int) { active = !std::uncaught_exception(); }
    return active ? 0 : 1;
}
